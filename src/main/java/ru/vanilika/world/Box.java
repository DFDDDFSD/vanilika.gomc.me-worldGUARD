package ru.vanilika.world;

import java.util.List;

public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public long volume() {
        return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
    }

    public static Box of(List<Change> changes) {
        int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE;
        int x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
        for (Change c : changes) {
            x1 = Math.min(x1, c.x());
            y1 = Math.min(y1, c.y());
            z1 = Math.min(z1, c.z());
            x2 = Math.max(x2, c.x());
            y2 = Math.max(y2, c.y());
            z2 = Math.max(z2, c.z());
        }
        return new Box(x1, y1, z1, x2, y2, z2);
    }
}
