package ru.vanilika.world;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class RegionManager {

    private final VanilikaWorld plugin;
    private final Map<String, Map<String, Region>> byWorld = new HashMap<>();

    public RegionManager(VanilikaWorld plugin) {
        this.plugin = plugin;
    }

    // ---------- хранение ----------

    public void load() {
        byWorld.clear();
        File f = new File(plugin.getDataFolder(), "regions.yml");
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection worlds = y.getConfigurationSection("regions");
        if (worlds == null) return;
        for (String w : worlds.getKeys(false)) {
            ConfigurationSection ws = worlds.getConfigurationSection(w);
            if (ws == null) continue;
            for (String id : ws.getKeys(false)) {
                ConfigurationSection c = ws.getConfigurationSection(id);
                if (c == null) continue;
                try {
                    boolean global = id.equals(Region.GLOBAL);
                    Region r = new Region(id, w, global);
                    if (!global) {
                        int[] a = parse(c.getString("min", "0,0,0"));
                        int[] b = parse(c.getString("max", "0,0,0"));
                        r.minX = a[0];
                        r.minY = a[1];
                        r.minZ = a[2];
                        r.maxX = b[0];
                        r.maxY = b[1];
                        r.maxZ = b[2];
                    }
                    r.priority = c.getInt("priority", 0);
                    r.owners.addAll(c.getStringList("owners"));
                    r.members.addAll(c.getStringList("members"));
                    ConfigurationSection fl = c.getConfigurationSection("flags");
                    if (fl != null) for (String k : fl.getKeys(false)) r.flags.put(k, fl.getString(k, ""));
                    byWorld.computeIfAbsent(w, k -> new LinkedHashMap<>()).put(id, r);
                } catch (Exception e) {
                    plugin.getLogger().warning("Не удалось загрузить регион " + id + ": " + e.getMessage());
                }
            }
        }
    }

    private static int[] parse(String s) {
        String[] p = s.split(",");
        return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())};
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Map<String, Region>> we : byWorld.entrySet()) {
            for (Region r : we.getValue().values()) {
                String p = "regions." + we.getKey() + "." + r.id + ".";
                if (!r.global) {
                    y.set(p + "min", r.minX + "," + r.minY + "," + r.minZ);
                    y.set(p + "max", r.maxX + "," + r.maxY + "," + r.maxZ);
                }
                y.set(p + "priority", r.priority);
                y.set(p + "owners", new ArrayList<>(r.owners));
                y.set(p + "members", new ArrayList<>(r.members));
                for (Map.Entry<String, String> fe : r.flags.entrySet()) y.set(p + "flags." + fe.getKey(), fe.getValue());
            }
        }
        try {
            y.save(new File(plugin.getDataFolder(), "regions.yml"));
        } catch (IOException e) {
            plugin.getLogger().severe("Не удалось сохранить regions.yml: " + e.getMessage());
        }
    }

    // ---------- доступ ----------

    public Map<String, Region> inWorld(String world) {
        return byWorld.computeIfAbsent(world, k -> new LinkedHashMap<>());
    }

    public Region get(String world, String id) {
        Map<String, Region> m = byWorld.get(world);
        return m == null ? null : m.get(id.toLowerCase(Locale.ROOT));
    }

    public Region global(String world) {
        Map<String, Region> m = byWorld.get(world);
        return m == null ? null : m.get(Region.GLOBAL);
    }

    public Region globalOrCreate(String world) {
        return inWorld(world).computeIfAbsent(Region.GLOBAL, k -> new Region(Region.GLOBAL, world, true));
    }

    public void add(Region r) {
        inWorld(r.world).put(r.id, r);
        save();
    }

    public void remove(Region r) {
        inWorld(r.world).remove(r.id);
        save();
    }

    public long countOwned(Player p) {
        long n = 0;
        for (Map<String, Region> m : byWorld.values()) {
            for (Region r : m.values()) if (!r.global && r.owners.contains(p.getUniqueId().toString())) n++;
        }
        return n;
    }

    /** Регионы в точке: выше приоритет — раньше в списке, при равенстве — меньший объём */
    public List<Region> at(World w, int x, int y, int z) {
        List<Region> out = new ArrayList<>();
        Map<String, Region> m = byWorld.get(w.getName());
        if (m == null) return out;
        for (Region r : m.values()) {
            if (!r.global && r.contains(x, y, z)) out.add(r);
        }
        out.sort(Comparator.comparingInt((Region r) -> -r.priority).thenComparingLong(Region::volume));
        return out;
    }

    public List<Region> at(Location l) {
        return at(l.getWorld(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    // ---------- проверки ----------

    /** Можно ли игроку действие primary (BUILD, BLOCK_BREAK, BLOCK_PLACE, INTERACT, CHEST_ACCESS) в этой точке */
    public boolean allowed(Player p, Location loc, Flag primary) {
        if (p.hasPermission("vguard.bypass")) return true;
        World w = loc.getWorld();
        List<Region> rs = at(loc);
        Flag fb = (primary == Flag.BLOCK_BREAK || primary == Flag.BLOCK_PLACE) ? Flag.BUILD : null;

        for (Region r : rs) {
            String v = r.flags.get(primary.id);
            if (v == null && fb != null) v = r.flags.get(fb.id);
            if (v != null) {
                if (v.equalsIgnoreCase("allow")) return true;
                return r.isMember(p);
            }
        }
        if (!rs.isEmpty()) {
            int top = rs.get(0).priority;
            for (Region r : rs) {
                if (r.priority < top) break;
                if (r.isMember(p)) return true;
            }
            return false;
        }
        Region g = global(w.getName());
        if (g != null) {
            String v = g.flags.get(primary.id);
            if (v == null && fb != null) v = g.flags.get(fb.id);
            if (v != null && v.equalsIgnoreCase("deny")) return false;
        }
        return true;
    }

    public String flagValue(Location loc, Flag f) {
        for (Region r : at(loc)) {
            String v = r.flags.get(f.id);
            if (v != null) return v;
        }
        Region g = global(loc.getWorld().getName());
        return g == null ? null : g.flags.get(f.id);
    }

    /** Состояние флага без участия игроков (взрывы, огонь, мобы...). По умолчанию def. */
    public boolean state(Location loc, Flag f, boolean def) {
        String v = flagValue(loc, f);
        if (v == null) return def;
        return v.equalsIgnoreCase("allow");
    }

    /** Запрещает ли регион вход/выход (deny) данному игроку */
    public boolean denies(Player p, List<Region> regions, Flag f) {
        if (p.hasPermission("vguard.bypass")) return false;
        for (Region r : regions) {
            String v = r.flags.get(f.id);
            if (v != null && v.equalsIgnoreCase("deny") && !r.isMember(p)) return true;
        }
        return false;
    }

    /** Первый чужой регион, пересекающийся с областью (для защиты от правок редактором) */
    public Region foreignRegion(Player p, World w, int x1, int y1, int z1, int x2, int y2, int z2) {
        if (p.hasPermission("vguard.bypass")) return null;
        Map<String, Region> m = byWorld.get(w.getName());
        if (m == null) return null;
        for (Region r : m.values()) {
            if (r.global || !r.intersects(x1, y1, z1, x2, y2, z2)) continue;
            String v = r.flags.get(Flag.BUILD.id);
            if (v != null && v.equalsIgnoreCase("allow")) continue;
            if (!r.isMember(p)) return r;
        }
        return null;
    }

    public String names(Set<String> set) {
        if (set.isEmpty()) return "нет";
        List<String> out = new ArrayList<>();
        for (String s : set) {
            if (s.startsWith("g:")) {
                out.add("группа " + s.substring(2));
            } else {
                try {
                    String n = Bukkit.getOfflinePlayer(UUID.fromString(s)).getName();
                    out.add(n == null ? s : n);
                } catch (IllegalArgumentException e) {
                    out.add(s);
                }
            }
        }
        return String.join(", ", out);
    }
}
