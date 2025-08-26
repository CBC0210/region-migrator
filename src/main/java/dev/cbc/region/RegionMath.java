package dev.cbc.region;

public final class RegionMath {
    // 512x512 blocks per region (32x32 chunks)
    public static int regionXOfBlock(int bx) { return floorDiv(bx, 512); }
    public static int regionZOfBlock(int bz) { return floorDiv(bz, 512); }

    public static int minX(int rx) { return rx * 512; }
    public static int maxX(int rx) { return minX(rx) + 511; }
    public static int minZ(int rz) { return rz * 512; }
    public static int maxZ(int rz) { return minZ(rz) + 511; }

    public static int centerX(int rx) { return minX(rx) + 256; }
    public static int centerZ(int rz) { return minZ(rz) + 256; }

    public static boolean inside(int rx, int rz, int bx, int bz) {
        return bx >= minX(rx) && bx <= maxX(rx) && bz >= minZ(rz) && bz <= maxZ(rz);
    }

    public static final class Bounds {
        public final int xL; public final int xR; public final int zN; public final int zS;
        public Bounds(int xL, int xR, int zN, int zS) { this.xL = xL; this.xR = xR; this.zN = zN; this.zS = zS; }
        @Override public String toString() { return "[("+xL+","+zN+") , ("+xR+","+zS+")]"; }
    }

    public static Bounds boundsOf(int rx, int rz) {
        return new Bounds(minX(rx), maxX(rx), minZ(rz), maxZ(rz));
    }

    private static int floorDiv(int a, int b) {
        int r = a / b;
        // if remainder and signs differ, round toward -inf
        if ((a ^ b) < 0 && (a % b != 0)) r--;
        return r;
    }
}
