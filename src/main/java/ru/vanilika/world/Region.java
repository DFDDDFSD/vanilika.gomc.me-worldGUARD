package ru.vanilika.world;

import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class Region {

    public static final String GLOBAL = "__global__";

    public final String id;
    public final String world;
    public final boolean global;
    public int minX, minY, minZ, maxX, maxY, maxZ;
    public int priority = 0;
    /** UUID игрока или "g:группа" (группа LuckPerms) */
    public final Set<String> owners = new LinkedHashSet<>();
    public final Set<String> members = new LinkedHashSet<>();
    public final Map<String, String> flags = new LinkedHashMap<>();

    public Region(String id, String world, boolean global) {
        this.id = id;
        this.world = world;
        this.global = global;
    }

    public boolean contains(int x, int y, int z) {
        if (global) return true;
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public boolean intersects(int x1, int y1, int z1, int x2, int y2, int z2) {
        if (global) return true;
        return x1 <= maxX && x2 >= minX && y1 <= maxY && y2 >= minY && z1 <= maxZ && z2 >= minZ;
    }

    public long volume() {
        if (global) return Long.MAX_VALUE;
        return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
    }

    private static boolean matches(Set<String> set, Player p) {
        if (set.contains(p.getUniqueId().toString())) return true;
        for (String s : set) {
            // группа LuckPerms: у игрока есть право group.<имя>
            if (s.startsWith("g:") && p.hasPermission("group." + s.substring(2))) return true;
        }
        return false;
    }

    public boolean isOwner(Player p) {
        return matches(owners, p);
    }

    public boolean isMember(Player p) {
        return isOwner(p) || matches(members, p);
    }
}
