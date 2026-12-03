package ru.vanilika.world;

/** Выделение игрока: две точки в одном мире */
public class Sel {

    public String world;
    public int[] p1;
    public int[] p2;

    public boolean complete() {
        return world != null && p1 != null && p2 != null;
    }

    public Box box() {
        return new Box(Math.min(p1[0], p2[0]), Math.min(p1[1], p2[1]), Math.min(p1[2], p2[2]),
                Math.max(p1[0], p2[0]), Math.max(p1[1], p2[1]), Math.max(p1[2], p2[2]));
    }

    public void set(Box b) {
        p1 = new int[]{b.minX(), b.minY(), b.minZ()};
        p2 = new int[]{b.maxX(), b.maxY(), b.maxZ()};
    }
}
