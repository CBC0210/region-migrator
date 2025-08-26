#!/usr/bin/env bash
# migrate_region.sh — Offline migrate one region (and related data) from legacy to main
# See rm.prompt.md for full design. This script implements:
# - Args parsing & validation
# - Optional auto-region from mod config/state
# - Non-fatal server-running check & confirm
# - Backup main destination region (keep N)
# - Offline upgrade of legacy world using main server JAR
# - Copy upgraded region/poi/structures/entities from legacy to main (same name)
# - Logging, lock, dry-run

set -Eeuo pipefail
IFS=$'\n\t'

# ----------------------------- Defaults & Globals -----------------------------
SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
TS=$(date +%Y%m%d-%H%M%S)
LOG_DIR="$SCRIPT_DIR/logs"
BACKUP_BASE="$SCRIPT_DIR/backups"
LOCK_FILE="$SCRIPT_DIR/.migrate.lock"
LOG_FILE="$LOG_DIR/migrate-$TS.log"

DIM=""
REGION_RX=""; REGION_RZ=""
LEGACY_WORLD_DIR=""
MAIN_WORLD_DIR=""
MAIN_SERVER_DIR=""
LEGACY_SERVER_DIR=""
DRY_RUN=false
BACKUP_KEEP=10
RAM="2G"
AUTO_REGION=false
IKNOW=false
SKIP_SHIFT=false # deprecated; shifting disabled

# For auto-region
CFG_PATH_DEFAULT="config/region-migrator/config.json"
ROLE=""
STORAGE_DIR="config/region-migrator"
STORAGE_DIR_ABS=""

# ----------------------------- Logging helpers -----------------------------
log() { echo "[$(date '+%F %T')] $*" | tee -a "$LOG_FILE" >&2; }
run() { log "+ $*"; if ! $DRY_RUN; then "$@"; fi }

fail() { log "ERROR: $*"; exit 1; }

# ----------------------------- Cleanup & lock -----------------------------
cleanup() {
  local ec=$?
  if [[ -f "$LOCK_FILE" ]]; then rm -f "$LOCK_FILE" || true; fi
  exit $ec
}
trap cleanup EXIT

acquire_lock() {
  if [[ -e "$LOCK_FILE" ]]; then
    log "Found lock file: $LOCK_FILE. Another migration may be running."
    fail "Refusing to run concurrently. Remove the lock if safe: $LOCK_FILE"
  fi
  echo $$ > "$LOCK_FILE"
}

# ----------------------------- Usage -----------------------------
usage() {
  cat <<'USAGE'
Usage:
  migrate_region.sh \
    --legacy-world <dir> \
    --main-world   <dir> \
  [--main-server-dir <dir>] [--legacy-server-dir <dir>] \
    --dim overworld|nether|end \
  [--region RX RZ] | [--auto-region] \
  [--backup-keep N] [--ram 2G] [--dry-run] [--i-know-what-im-doing]

Required:
  --legacy-world <dir>      Path to the LEGACY world directory (source of region).
  --main-world <dir>        Path to the MAIN world directory (destination of region).
  --dim overworld|nether|end   Which dimension the region belongs to.

Choose region via ONE of:
  --region RX RZ                   Explicit region coordinates (same name copy).
  --auto-region                    Auto-read from MAIN server's state file:
                  - MAIN: config/region-migrator/config.json (storageDir), then <storageDir>/main_region.json -> (rx, rz, dim)
                  If DIM isn't provided via CLI, it will be taken from the state file if present.

Options:
  --main-server-dir <dir>  Directory containing your main server jar (server.jar, fabric-server-*.jar, etc).
               If omitted, defaults to the parent directory of --main-world.
  --legacy-server-dir <dir> Directory containing your legacy server config/state. If omitted,
               defaults to the parent directory of --legacy-world.
  --backup-keep N    Keep only the latest N backup sets (default: 10).
  --ram SIZE         Max heap for the offline upgrade run (default: 2G). Examples: 2G, 4096m.
  --dry-run          Print actions without touching files.
  (Shifting disabled) This script now copies files using the same region name; no Python/venv required.
  --i-know-what-im-doing  Skip server-running warnings.
  -h, --help         Show this help and exit.

What this script does:
  1) Creates a lock to prevent concurrent runs; logs to region_migrator/logs/.
  2) Warns if common MC ports (25565/25566) are listening (non-fatal).
  3) Backs up MAIN destination files to region_migrator/backups/<dim>/<x_z>-<timestamp>/:
     - Region:      <main>/.../region/r.<x>.<z>.mca
     - POI (dest):  prefer poi/r.<x>.<z>.mca, fallback data/poi/<x>_<z>.dat
     - Structures:  any data/structures/**/<x>_<z>.*
  4) Copies LEGACY world into region_migrator/upgrade-tmp/ and accepts EULA.
  5) Finds a server jar under --main-server-dir and runs: java -Xmx<RAM> -jar <jar> nogui \
     --forceUpgrade --eraseCache --world <upgrade-tmp/<world>> (no actual server start).
  6) Copies upgraded files from LEGACY temp to MAIN using the same region name (no renaming):
    - Region:     r.<x>.<z>.mca -> r.<x>.<z>.mca
    - Entities:   r.<x>.<z>.mca -> r.<x>.<z>.mca
    - POI:        keep same coords name
    - Structures: keep same coords name
  7) Prints a summary and backup location. You start the main server manually afterwards.

Dimension path mapping:
  overworld: <world>/region/
  nether:    <world>/DIM-1/region/
  end:       <world>/DIM1/region/

Requirements:
  - bash, coreutils, find
  - jq (only when using --auto-region)
  - Java (for running the main server jar offline upgrade)

Examples:
  Explicit region (overworld):
    migrate_region.sh \
      --legacy-world /srv/legacy/world \
      --main-world   /srv/main/world \
      --dim overworld \
      --region 1 1 \
      --backup-keep 10 \
      --ram 2G

  Auto-region (nether) using the mod's state file on MAIN:
    migrate_region.sh \
      --legacy-world /srv/legacy/world \
      --main-world   /srv/main/world \
      --dim nether \
      --auto-region

Notes:
  - Run this script from the region_migrator/ directory for the default paths to align.
  - We do not stop/start servers for you. Ensure both servers are stopped before migration.
USAGE
}

# ----------------------------- Arg parsing -----------------------------
if [[ $# -eq 0 ]]; then usage; exit 1; fi
while [[ $# -gt 0 ]]; do
  case "$1" in
    --dim) DIM=${2:-}; shift 2;;
  --region) REGION_RX=${2:-}; REGION_RZ=${3:-}; shift 3;;
  # Back-compat alias (optional): allow --from to map to --region
  --from) REGION_RX=${2:-}; REGION_RZ=${3:-}; shift 3;;
    --legacy-world) LEGACY_WORLD_DIR=${2:-}; shift 2;;
    --main-world)   MAIN_WORLD_DIR=${2:-};   shift 2;;
    --main-server-dir) MAIN_SERVER_DIR=${2:-}; shift 2;;
  --legacy-server-dir) LEGACY_SERVER_DIR=${2:-}; shift 2;;
    --dry-run) DRY_RUN=true; shift;;
    --backup-keep) BACKUP_KEEP=${2:-}; shift 2;;
    --ram) RAM=${2:-}; shift 2;;
    --auto-region) AUTO_REGION=true; shift;;
  # no-op (deprecated): --skip-shift
  --skip-shift) shift;;
    --i-know-what-im-doing) IKNOW=true; shift;;
    -h|--help) usage; exit 0;;
    *) fail "Unknown arg: $1";;
  esac
done

mkdir -p "$LOG_DIR" || true
log "Starting migrate_region: TS=$TS"

# ----------------------------- Helpers -----------------------------
require_dir() { [[ -d "$1" ]] || fail "Directory not found: $1"; }
require_file() { [[ -f "$1" ]] || fail "File not found: $1"; }
require_int() { [[ "$1" =~ ^-?[0-9]+$ ]] || fail "Not an integer: $1"; }

map_dim_paths() {
  local world_dir=$1
  local dim=$2
  case "$dim" in
    overworld) echo "$world_dir/region";;
    nether)    echo "$world_dir/DIM-1/region";;
    end)       echo "$world_dir/DIM1/region";;
    *) fail "Invalid dim: $dim";;
  esac
}

# For entity storage directories mirroring region paths
entities_dir_for() {
  local world_dir=$1
  local dim=$2
  case "$dim" in
    overworld) echo "$world_dir/entities";;
    nether)    echo "$world_dir/DIM-1/entities";;
    end)       echo "$world_dir/DIM1/entities";;
    *) fail "Invalid dim: $dim";;
  esac
}

poi_candidates_for() {
  local base=$1 x=$2 z=$3
  # prefer poi mca, then data/poi dat — print one path per line to preserve spaces
  printf '%s\n' "$base/poi/r.$x.$z.mca"
  printf '%s\n' "$base/data/poi/${x}_${z}.dat"
}

structures_candidates_for() {
  local base=$1 x=$2 z=$3
  # find any files under data/structures/** matching X_Z.*
  find "$base/data/structures" -type f -name "${x}_${z}.*" 2>/dev/null || true
}

basename_world() { basename "$1"; }

find_main_server_jar() {
  local dir=$1
  # priority: server.jar -> fabric-server-*.jar -> *paper*.jar -> *server*.jar -> *.jar
  local pattern cand
  for pattern in 'server.jar' 'fabric-server-*.jar' '*paper*.jar' '*server*.jar' '*.jar'; do
    cand=$(find "$dir" -maxdepth 1 -type f -name "$pattern" -printf '%p\n' 2>/dev/null | head -n1 || true)
    if [[ -n "$cand" ]]; then echo "$cand"; return; fi
  done
  return 1
}

sorted_keep_latest() {
  # Args: dir keep
  local dir=$1 keep=$2
  [[ -d "$dir" ]] || return 0
  local i=0
  # Sort entries reverse and process with null delimiters to preserve spaces
  while IFS= read -r -d '' name; do
    i=$((i+1))
    if (( i > keep )); then
      run rm -rf "$dir/$name"
    fi
  done < <(find "$dir" -mindepth 1 -maxdepth 1 -printf '%f\0' | sort -z -r)
}

check_servers_running() {
  if $IKNOW; then return 0; fi
  log "Checking common Minecraft ports... (non-fatal)"
  local busy=false
  if command -v ss >/dev/null 2>&1; then
    ss -ltn | grep -E ':(25565|25566) ' && busy=true || true
  elif command -v lsof >/dev/null 2>&1; then
    lsof -iTCP -sTCP:LISTEN -P | grep -E ':2556[5-6]' && busy=true || true
  fi
  if [[ "$busy" == true ]]; then
    log "WARNING: Detected listening Minecraft-like port(s). Please ensure servers are stopped."
  else
    log "No typical listening ports found (25565/25566)."
  fi
}

read_auto_region() {
  # Read storageDir from MAIN server config, then load main_region.json for (rx, rz, dim)
  local base_main="$MAIN_SERVER_DIR"
  local cfg_main="$base_main/$CFG_PATH_DEFAULT"
  local sd_main="config/region-migrator"

  if [[ -f "$cfg_main" ]]; then
    log "Reading MAIN config: $cfg_main"
    local tmp
    tmp=$(jq -r '.storageDir // empty' "$cfg_main" 2>/dev/null || echo "")
    [[ -n "$tmp" ]] && sd_main="$tmp"
  else
    log "MAIN config not found at $cfg_main (using default)."
  fi

  # Resolve absolute storage path for MAIN
  local main_store_abs
  if [[ "$sd_main" == /* ]]; then main_store_abs="$sd_main"; else main_store_abs="$base_main/$sd_main"; fi
  STORAGE_DIR_ABS="$main_store_abs"

  local main_json="$main_store_abs/main_region.json"
  if [[ -f "$main_json" ]]; then
    local dimB rxB rzB
    dimB=$(jq -r '.dim // empty' "$main_json" 2>/dev/null || echo "")
    rxB=$(jq -r '.rx // empty'  "$main_json" 2>/dev/null || echo "")
    rzB=$(jq -r '.rz // empty'  "$main_json" 2>/dev/null || echo "")
    [[ -z "${DIM:-}" ]] && DIM="$dimB"
    REGION_RX="$rxB"; REGION_RZ="$rzB"
  else
    fail "main_region.json not found at $main_json for --auto-region"
  fi

  log "Auto-region resolved from MAIN: DIM=${DIM:-}, REGION=(${REGION_RX:-},${REGION_RZ:-}) via $main_json"
}

# ----------------------------- Validate -----------------------------
acquire_lock

# Derive server dirs from world dirs if not provided
if [[ -z "$MAIN_SERVER_DIR" && -n "${MAIN_WORLD_DIR:-}" ]]; then MAIN_SERVER_DIR=$(dirname "$MAIN_WORLD_DIR"); fi
if [[ -z "$LEGACY_SERVER_DIR" && -n "${LEGACY_WORLD_DIR:-}" ]]; then LEGACY_SERVER_DIR=$(dirname "$LEGACY_WORLD_DIR"); fi

# Ensure jq exists for auto-region and read state after server dirs are known
if $AUTO_REGION; then
  command -v jq >/dev/null 2>&1 || fail "jq is required for --auto-region. Please install jq."
  read_auto_region
fi

# dim is still required to locate folders
[[ -z "$DIM" ]] && fail "--dim is required"
if [[ -z "${REGION_RX:-}" || -z "${REGION_RZ:-}" ]]; then
  fail "Region coordinates are missing. Provide --region RX RZ or ensure MAIN state file exists under $STORAGE_DIR_ABS."
fi
require_int "$REGION_RX"; require_int "$REGION_RZ"
require_dir "$LEGACY_WORLD_DIR"; require_dir "$MAIN_WORLD_DIR"; require_dir "$MAIN_SERVER_DIR"; require_dir "$LEGACY_SERVER_DIR"

check_servers_running

log "Plan: dim=$DIM, region=($REGION_RX,$REGION_RZ)"
log "Legacy world: $LEGACY_WORLD_DIR"
log "Main world:   $MAIN_WORLD_DIR"
log "Main server dir: $MAIN_SERVER_DIR"
log "Legacy server dir: $LEGACY_SERVER_DIR"
log "Backup keep: $BACKUP_KEEP, RAM: $RAM, dry-run: $DRY_RUN"

# ----------------------------- Paths & backup -----------------------------
LEGACY_REGION_DIR=$(map_dim_paths "$LEGACY_WORLD_DIR" "$DIM")
MAIN_REGION_DIR=$(map_dim_paths   "$MAIN_WORLD_DIR"   "$DIM")
LEGACY_ENTITIES_DIR=$(entities_dir_for "$LEGACY_WORLD_DIR" "$DIM")
MAIN_ENTITIES_DIR=$(entities_dir_for   "$MAIN_WORLD_DIR"   "$DIM")

require_dir "$LEGACY_REGION_DIR"; require_dir "$MAIN_REGION_DIR"

# Destination uses the same region name (no renaming)
DST_REGION_FILE="$MAIN_REGION_DIR/r.$REGION_RX.$REGION_RZ.mca"

# Backup target files (region, poi, structures)
BACKUP_DIR="$BACKUP_BASE/$DIM/${REGION_RX}_${REGION_RZ}-$TS"
run mkdir -p "$BACKUP_DIR"

backup_if_exists() {
  local path=$1
  if [[ -f "$path" ]]; then
    run cp -f -- "$path" "$BACKUP_DIR/"
  fi
}

log "Backing up destination region & data to $BACKUP_DIR"
backup_if_exists "$DST_REGION_FILE"
# Entities dest candidate
backup_if_exists "$MAIN_ENTITIES_DIR/r.$REGION_RX.$REGION_RZ.mca"
# POI dest candidates (x,z)
while read -r poi; do [[ -n "$poi" ]] && backup_if_exists "$poi"; done < <(poi_candidates_for "$MAIN_WORLD_DIR" "$REGION_RX" "$REGION_RZ")
# Structures dest matches (x_z)
while read -r sf; do [[ -n "$sf" ]] && backup_if_exists "$sf"; done < <(structures_candidates_for "$MAIN_WORLD_DIR" "$REGION_RX" "$REGION_RZ")

# Retention
sorted_keep_latest "$BACKUP_BASE/$DIM" "$BACKUP_KEEP"

# ----------------------------- Offline upgrade -----------------------------
UPGRADE_WORK="$SCRIPT_DIR/upgrade-tmp"
run rm -rf "$UPGRADE_WORK"
run mkdir -p "$UPGRADE_WORK"

WORLD_NAME=$(basename_world "$LEGACY_WORLD_DIR")
UPG_WORLD="$UPGRADE_WORK/$WORLD_NAME"
log "Copy legacy world to temp: $UPG_WORLD"
run cp -a "$LEGACY_WORLD_DIR" "$UPG_WORLD"

# Accept EULA in temp world dir (server reads it in CWD, but having it here doesn't hurt)
echo "eula=true" | tee -a "$UPGRADE_WORK/eula.txt" >/dev/null

MAIN_JAR=$(find_main_server_jar "$MAIN_SERVER_DIR") || fail "No server jar found in $MAIN_SERVER_DIR"
log "Using server jar: $MAIN_JAR"

# Run forceUpgrade without starting a server; allow absolute world path
( cd "$MAIN_SERVER_DIR" && run java -Xmx"$RAM" -jar "$MAIN_JAR" nogui --forceUpgrade --eraseCache --world "$UPG_WORLD" )

# Shifting disabled: we do a straight copy with same region name; no Python/venv.
log "Shifting disabled: copying files with same region name."

# ----------------------------- Copy files -----------------------------
log "Copying upgraded region/poi/structures from temp upgraded world to main"
# Recompute source paths from upgraded temp world
SRC_COPY_WORLD="$UPG_WORLD"
SRC_REGION_DIR=$(map_dim_paths "$SRC_COPY_WORLD" "$DIM")
SRC_REGION_FILE="$SRC_REGION_DIR/r.$REGION_RX.$REGION_RZ.mca"
# Region
require_file "$SRC_REGION_FILE"
run cp -f -- "$SRC_REGION_FILE" "$DST_REGION_FILE"

# Entities: copy if present
copy_entities() {
  local base_src=$1 base_dst=$2 rx=$3 rz=$4 dim=$5
  local src_dir dst_dir
  src_dir=$(entities_dir_for "$base_src" "$dim")
  dst_dir=$(entities_dir_for "$base_dst" "$dim")
  local src_ent="$src_dir/r.$rx.$rz.mca"
  local dst_ent="$dst_dir/r.$rx.$rz.mca"
  if [[ -f "$src_ent" ]]; then
    run mkdir -p "$dst_dir"
    run cp -f -- "$src_ent" "$dst_ent"
  fi
}
# same-name copy
copy_entities "$SRC_COPY_WORLD" "$MAIN_WORLD_DIR" "$REGION_RX" "$REGION_RZ" "$DIM"
# POI: prefer mca else dat; from uses fromX/Z; dest should be toX/Z and keep relative layout
copy_poi() {
  local base_src=$1 base_dst=$2 rx=$3 rz=$4
  local src_mca="$base_src/poi/r.$rx.$rz.mca"
  local dst_mca="$base_dst/poi/r.$rx.$rz.mca"
  local src_dat="$base_src/data/poi/${rx}_${rz}.dat"
  local dst_dat="$base_dst/data/poi/${rx}_${rz}.dat"
  if [[ -f "$src_mca" ]]; then
    run mkdir -p "$base_dst/poi"
    run cp -f -- "$src_mca" "$dst_mca"
    return
  fi
  if [[ -f "$src_dat" ]]; then
    run mkdir -p "$base_dst/data/poi"
    run cp -f -- "$src_dat" "$dst_dat"
    return
  fi
}
copy_poi "$SRC_COPY_WORLD" "$MAIN_WORLD_DIR" "$REGION_RX" "$REGION_RZ"

# Structures: copy all matching fromX_fromZ.* to matching paths with toX_toZ.*
copy_structures() {
  local base_src=$1 base_dst=$2 rx=$3 rz=$4
  local rel
  while IFS= read -r abs; do
    [[ -z "$abs" ]] && continue
    rel=${abs#"$base_src/"}
    local rel_dir=$(dirname "$rel")
    local src_name=$(basename "$rel")
    local dst_name="$src_name" # same x_z
    run mkdir -p "$base_dst/$rel_dir"
    run cp -f -- "$abs" "$base_dst/$rel_dir/$dst_name"
  done < <(structures_candidates_for "$base_src" "$rx" "$rz")
}
copy_structures "$SRC_COPY_WORLD" "$MAIN_WORLD_DIR" "$REGION_RX" "$REGION_RZ"

# Summary
log "Done. Backups at: $BACKUP_DIR"
log "Replaced (same name): $DST_REGION_FILE (and related entities/POI/structures if present)"
log "You may now start the main server manually."

exit 0
