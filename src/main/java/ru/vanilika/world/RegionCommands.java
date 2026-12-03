package ru.vanilika.world;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.*;

/** Команды регионов: /rg define, claim, flag, addmember ... */
public class RegionCommands implements TabExecutor {

    private static final List<String> SUBS = List.of("define", "redefine", "claim", "remove", "list", "info", "flags",
            "flag", "addowner", "addmember", "removeowner", "removemember", "priority", "teleport", "select", "reload");

    private final VanilikaWorld plugin;
    private final RegionManager regions;

    public RegionCommands(VanilikaWorld plugin) {
        this.plugin = plugin;
        this.regions = plugin.regions();
    }

    private Region lookup(World w, String id) {
        if (id.equalsIgnoreCase(Region.GLOBAL)) return regions.globalOrCreate(w.getName());
        return regions.get(w.getName(), id);
    }

    /** Есть ли право: админское vguard.<sub> или владелец региона с vguard.own */
    private boolean can(Player p, String sub, Region r) {
        if (p.hasPermission("vguard." + sub)) return true;
        return r != null && !r.global && plugin.getConfig().getBoolean("owners-can-manage", true)
                && p.hasPermission("vguard.own") && r.isOwner(p);
    }

    private void help(CommandSender s, String label) {
        plugin.msg(s, "&fРегионы (&7/" + label + " <команда>&f):");
        plugin.msg(s, "&7Создание: &fdefine, redefine, claim, remove, select, teleport");
        plugin.msg(s, "&7Информация: &flist, info, flags");
        plugin.msg(s, "&7Доступ: &faddowner, addmember, removeowner, removemember (игрок или &fg:группа&7)");
        plugin.msg(s, "&7Настройка: &fflag <регион> <флаг> <значение>, priority");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender, label);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!SUBS.contains(sub)) {
            help(sender, label);
            return true;
        }
        if (sub.equals("reload")) {
            if (!sender.hasPermission("vguard.reload")) {
                plugin.msg(sender, "&cНет прав.");
                return true;
            }
            plugin.reloadConfig();
            regions.load();
            plugin.spawn().reload();
            plugin.msg(sender, "&aНастройки и регионы перезагружены.");
            return true;
        }
        if (!(sender instanceof Player p)) {
            plugin.msg(sender, "&cЭту команду может использовать только игрок.");
            return true;
        }
        String[] a = Arrays.copyOfRange(args, 1, args.length);
        World w = p.getWorld();
        switch (sub) {
            case "define", "redefine", "claim" -> defineLike(p, sub, a);
            case "remove" -> {
                Region r = need(p, a, 0);
                if (r == null) return true;
                if (!can(p, "remove", r)) {
                    plugin.msg(p, "&cУ вас нет права удалять этот регион.");
                    return true;
                }
                if (r.global) {
                    plugin.msg(p, "&cГлобальный регион удалить нельзя, только убрать флаги.");
                    return true;
                }
                regions.remove(r);
                plugin.msg(p, "&aРегион &f" + r.id + " &aудалён.");
            }
            case "list" -> list(p, a);
            case "info" -> info(p, a);
            case "flags" -> {
                plugin.msg(p, "&dДоступные флаги:");
                for (Flag f : Flag.values()) {
                    plugin.msg(p, "&f" + f.id + " &8— &7" + f.description + (f.string ? " &8(текст)" : " &8(allow/deny)"));
                }
            }
            case "flag" -> flag(p, a);
            case "addowner", "addmember", "removeowner", "removemember" -> members(p, sub, a);
            case "priority" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: /rg priority <регион> <число>");
                    return true;
                }
                Region r = need(p, a, 0);
                if (r == null) return true;
                if (!p.hasPermission("vguard.priority")) {
                    plugin.msg(p, "&cНет прав.");
                    return true;
                }
                try {
                    r.priority = Integer.parseInt(a[1]);
                } catch (NumberFormatException e) {
                    plugin.msg(p, "&cНужно целое число.");
                    return true;
                }
                regions.save();
                plugin.msg(p, "&aПриоритет региона &f" + r.id + " &aустановлен: &f" + r.priority);
            }
            case "teleport" -> {
                Region r = need(p, a, 0);
                if (r == null) return true;
                if (!p.hasPermission("vguard.teleport")) {
                    plugin.msg(p, "&cНет прав.");
                    return true;
                }
                if (r.global) {
                    plugin.msg(p, "&cУ глобального региона нет координат.");
                    return true;
                }
                int cx = (r.minX + r.maxX) / 2, cz = (r.minZ + r.maxZ) / 2;
                int y = w.getHighestBlockYAt(cx, cz) + 1;
                p.teleport(new Location(w, cx + 0.5, y, cz + 0.5, p.getLocation().getYaw(), p.getLocation().getPitch()));
                plugin.msg(p, "&aТелепорт в регион &f" + r.id);
            }
            case "select" -> {
                Region r = need(p, a, 0);
                if (r == null) return true;
                if (!p.hasPermission("vguard.select") && !can(p, "select", r)) {
                    plugin.msg(p, "&cНет прав.");
                    return true;
                }
                if (r.global) {
                    plugin.msg(p, "&cГлобальный регион выделить нельзя.");
                    return true;
                }
                Sel s = plugin.edit().sel(p);
                s.world = w.getName();
                s.set(new Box(r.minX, r.minY, r.minZ, r.maxX, r.maxY, r.maxZ));
                plugin.msg(p, "&aРегион &f" + r.id + " &aвыделен. Объём: &f" + r.volume());
            }
            default -> help(p, label);
        }
        return true;
    }

    private Region need(Player p, String[] a, int idx) {
        if (a.length <= idx) {
            plugin.msg(p, "&cУкажите название региона.");
            return null;
        }
        Region r = lookup(p.getWorld(), a[idx]);
        if (r == null) plugin.msg(p, "&cРегион &f" + a[idx] + " &cне найден в этом мире.");
        return r;
    }

    private UUID resolve(Player p, String name) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        if (!op.isOnline() && !op.hasPlayedBefore()) {
            plugin.msg(p, "&cИгрок &f" + name + " &cне найден (он должен хотя бы раз зайти на сервер).");
            return null;
        }
        return op.getUniqueId();
    }

    // ====================== define / redefine / claim ======================

    private void defineLike(Player p, String sub, String[] a) {
        if (a.length < 1) {
            plugin.msg(p, "&cИспользование: /rg " + sub + " <название> " + (sub.equals("define") ? "[владельцы...] [-e]" : "[-e]"));
            return;
        }
        if (!p.hasPermission("vguard." + sub)) {
            plugin.msg(p, "&cУ вас нет права &fvguard." + sub);
            return;
        }
        Sel s = plugin.edit().sel(p);
        if (!s.complete() || !s.world.equals(p.getWorld().getName())) {
            plugin.msg(p, "&cСначала выделите область: &f//wand &cили &f//pos1 &cи &f//pos2");
            return;
        }
        World w = p.getWorld();
        boolean expand = Arrays.asList(a).contains("-e");
        Box b = s.box();
        if (expand) b = new Box(b.minX(), w.getMinHeight(), b.minZ(), b.maxX(), w.getMaxHeight() - 1, b.maxZ());

        String id = a[0].toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{1,32}") || id.equals(Region.GLOBAL)) {
            plugin.msg(p, "&cНазвание: латиница, цифры, _ и -, до 32 символов.");
            return;
        }
        Region existing = regions.get(w.getName(), id);

        if (sub.equals("redefine")) {
            if (existing == null) {
                plugin.msg(p, "&cРегион не найден.");
                return;
            }
            apply(existing, b);
            regions.save();
            plugin.msg(p, "&aГраницы региона &f" + id + " &aобновлены.");
            return;
        }
        if (existing != null) {
            plugin.msg(p, "&cРегион с таким названием уже есть.");
            return;
        }

        Region r = new Region(id, w.getName(), false);
        apply(r, b);

        if (sub.equals("claim")) {
            long volume = b.volume();
            int maxVol = Perms.limit(p, "vguard.limit.volume.", plugin.getConfig().getInt("limits.default-volume", 20000));
            int maxRegions = Perms.limit(p, "vguard.limit.regions.", plugin.getConfig().getInt("limits.default-regions", 3));
            if (volume > maxVol) {
                plugin.msg(p, "&cСлишком большой участок: &f" + volume + " &cблоков. Ваш лимит: &f" + maxVol + "&c.");
                return;
            }
            if (regions.countOwned(p) >= maxRegions && !p.hasPermission("vguard.bypass")) {
                plugin.msg(p, "&cВы уже владеете максимумом участков: &f" + maxRegions + "&c.");
                return;
            }
            for (Region o : regions.inWorld(w.getName()).values()) {
                if (o.global || !o.intersects(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) continue;
                if (!o.isOwner(p) && !p.hasPermission("vguard.bypass")) {
                    plugin.msg(p, "&cУчасток пересекается с чужим регионом: &f" + o.id + "&c.");
                    return;
                }
            }
            r.owners.add(p.getUniqueId().toString());
        } else {
            for (int i = 1; i < a.length; i++) {
                if (a[i].equals("-e")) continue;
                if (a[i].startsWith("g:")) r.owners.add(a[i].toLowerCase(Locale.ROOT));
                else {
                    UUID id2 = resolve(p, a[i]);
                    if (id2 == null) return;
                    r.owners.add(id2.toString());
                }
            }
        }
        regions.add(r);
        plugin.msg(p, "&aРегион &f" + id + " &aсоздан. Объём: &f" + r.volume() + "&a. Владельцы: &f" + regions.names(r.owners));
    }

    private void apply(Region r, Box b) {
        r.minX = b.minX();
        r.minY = b.minY();
        r.minZ = b.minZ();
        r.maxX = b.maxX();
        r.maxY = b.maxY();
        r.maxZ = b.maxZ();
    }

    // ====================== список и информация ======================

    private void list(Player p, String[] a) {
        if (!p.hasPermission("vguard.list")) {
            plugin.msg(p, "&cНет прав.");
            return;
        }
        List<Region> all = new ArrayList<>();
        for (Region r : regions.inWorld(p.getWorld().getName()).values()) if (!r.global) all.add(r);
        if (all.isEmpty()) {
            plugin.msg(p, "&7В этом мире нет регионов.");
            return;
        }
        int page = 1;
        if (a.length > 0) {
            try {
                page = Math.max(1, Integer.parseInt(a[0]));
            } catch (NumberFormatException ignored) {
            }
        }
        int per = 10;
        int pages = (all.size() + per - 1) / per;
        page = Math.min(page, pages);
        plugin.msg(p, "&dРегионы мира &8(стр. " + page + "/" + pages + ")&d:");
        for (int i = (page - 1) * per; i < Math.min(all.size(), page * per); i++) {
            Region r = all.get(i);
            plugin.msg(p, "&f" + r.id + " &8— &7приоритет " + r.priority + ", владельцы: " + regions.names(r.owners));
        }
    }

    private void info(Player p, String[] a) {
        Region r;
        if (a.length > 0) {
            r = lookup(p.getWorld(), a[0]);
            if (r == null) {
                plugin.msg(p, "&cРегион не найден.");
                return;
            }
        } else {
            List<Region> here = regions.at(p.getLocation());
            if (here.isEmpty()) {
                plugin.msg(p, "&7Здесь нет регионов. Укажите название: /rg info <регион>");
                return;
            }
            r = here.get(0);
        }
        if (!p.hasPermission("vguard.info")) {
            plugin.msg(p, "&cНет прав.");
            return;
        }
        plugin.msg(p, "&dРегион &f" + r.id + " &8(" + r.world + ")");
        if (!r.global) {
            plugin.msg(p, "&7Границы: &f" + r.minX + "," + r.minY + "," + r.minZ + " &7→ &f" + r.maxX + "," + r.maxY + "," + r.maxZ
                    + " &8(" + r.volume() + " блоков)");
        }
        plugin.msg(p, "&7Приоритет: &f" + r.priority);
        plugin.msg(p, "&7Владельцы: &f" + regions.names(r.owners));
        plugin.msg(p, "&7Участники: &f" + regions.names(r.members));
        if (r.flags.isEmpty()) {
            plugin.msg(p, "&7Флаги: &fнет");
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : r.flags.entrySet()) {
                if (sb.length() > 0) sb.append("&8, ");
                sb.append("&f").append(e.getKey()).append("&7=").append(e.getValue());
            }
            plugin.msg(p, "&7Флаги: " + sb);
        }
    }

    // ====================== флаги и участники ======================

    private void flag(Player p, String[] a) {
        if (a.length < 2) {
            plugin.msg(p, "&cИспользование: /rg flag <регион> <флаг> [значение]  &7(список: /rg flags)");
            return;
        }
        Region r = need(p, a, 0);
        if (r == null) return;
        if (!can(p, "flag", r)) {
            plugin.msg(p, "&cУ вас нет права менять флаги этого региона.");
            return;
        }
        Flag f = Flag.byId(a[1]);
        if (f == null) {
            plugin.msg(p, "&cНеизвестный флаг. Список: /rg flags");
            return;
        }
        if (a.length == 2) {
            r.flags.remove(f.id);
            regions.save();
            plugin.msg(p, "&7Флаг &f" + f.id + " &7убран у региона &f" + r.id + "&7.");
            return;
        }
        String value = String.join(" ", Arrays.copyOfRange(a, 2, a.length)).trim();
        if (value.equalsIgnoreCase("none")) {
            r.flags.remove(f.id);
        } else if (f.string) {
            r.flags.put(f.id, value);
        } else {
            String v = value.toLowerCase(Locale.ROOT);
            if (!v.equals("allow") && !v.equals("deny")) {
                plugin.msg(p, "&cЗначение: allow, deny или none.");
                return;
            }
            r.flags.put(f.id, v);
        }
        regions.save();
        plugin.msg(p, "&aФлаг &f" + f.id + " &aу региона &f" + r.id + " &aустановлен: &f" + r.flags.getOrDefault(f.id, "убран"));
    }

    private void members(Player p, String sub, String[] a) {
        if (a.length < 2) {
            plugin.msg(p, "&cИспользование: /rg " + sub + " <регион> <игрок|g:группа>...");
            return;
        }
        Region r = need(p, a, 0);
        if (r == null) return;
        if (r.global) {
            plugin.msg(p, "&cУ глобального региона нет участников.");
            return;
        }
        if (!can(p, sub, r)) {
            plugin.msg(p, "&cУ вас нет права на это действие в регионе &f" + r.id + "&c.");
            return;
        }
        boolean owner = sub.endsWith("owner");
        boolean add = sub.startsWith("add");
        Set<String> set = owner ? r.owners : r.members;
        for (int i = 1; i < a.length; i++) {
            String entry;
            if (a[i].toLowerCase(Locale.ROOT).startsWith("g:")) {
                entry = a[i].toLowerCase(Locale.ROOT);
            } else {
                UUID id = resolve(p, a[i]);
                if (id == null) return;
                entry = id.toString();
            }
            if (add) set.add(entry);
            else set.remove(entry);
        }
        regions.save();
        plugin.msg(p, "&a" + (owner ? "Владельцы" : "Участники") + " региона &f" + r.id + "&a: &f" + regions.names(set));
    }

    // ====================== подсказки ======================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBS) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && sender instanceof Player p
                && List.of("redefine", "remove", "info", "flag", "addowner", "addmember", "removeowner", "removemember",
                "priority", "teleport", "select").contains(sub)) {
            for (Region r : regions.inWorld(p.getWorld().getName()).values()) out.add(r.id);
        } else if (sub.equals("flag") && args.length == 3) {
            for (Flag f : Flag.values()) out.add(f.id);
        } else if (sub.equals("flag") && args.length == 4) {
            Flag f = Flag.byId(args[2]);
            if (f != null && !f.string) out.addAll(List.of("allow", "deny", "none"));
        } else if (sub.contains("owner") || sub.contains("member")) {
            if (args.length >= 3) for (Player pl : Bukkit.getOnlinePlayers()) out.add(pl.getName());
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
