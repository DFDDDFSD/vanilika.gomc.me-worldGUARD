package ru.vanilika.world;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ChestBoat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Защита зоны вокруг спавна: внутри радиуса нельзя ставить, ломать и менять блоки.
 * Сообщения дружелюбные (без красного), с подсказкой, на сколько блоков отойти и куда.
 */
public class SpawnProtection implements Listener, CommandExecutor {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final String[] DIR_NAMES = {"север", "северо-восток", "восток", "юго-восток", "юг", "юго-запад", "запад", "северо-запад"};
    private static final String[] DIR_ARROWS = {"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"};

    private final VanilikaWorld plugin;
    private final Map<UUID, Long> chatTime = new HashMap<>();
    private final Map<UUID, Long> exitCooldown = new HashMap<>();

    private boolean enabled;
    private double radius;
    private List<String> worlds;
    private boolean blockContainers;
    private boolean blockUse;
    private boolean worldProtect;
    private long messageCooldownMs;

    public SpawnProtection(VanilikaWorld plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        enabled = cfg.getBoolean("spawn-protection.enabled", true);
        radius = Math.max(1, cfg.getDouble("spawn-protection.radius", 250));
        worlds = cfg.getStringList("spawn-protection.worlds");
        blockContainers = cfg.getBoolean("spawn-protection.block-containers", true);
        blockUse = cfg.getBoolean("spawn-protection.block-use", false);
        worldProtect = cfg.getBoolean("spawn-protection.protect-from-explosions-and-mobs", true);
        messageCooldownMs = cfg.getLong("spawn-protection.message-cooldown", 8) * 1000L;
    }

    // ====================== зона ======================

    public boolean inZone(Location loc) {
        if (!enabled) return false;
        World w = loc.getWorld();
        if (w == null) return false;
        if (!worlds.isEmpty() && !worlds.contains(w.getName())) return false;
        Location s = w.getSpawnLocation();
        double dx = loc.getX() - s.getX();
        double dz = loc.getZ() - s.getZ();
        return dx * dx + dz * dz <= radius * radius;
    }

    private boolean bypass(Player p) {
        return p.hasPermission("vguard.bypass") || p.hasPermission("vguard.spawn.bypass");
    }

    private static int dirIndex(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        if (angle < 0) angle += 360;
        return (int) Math.round(angle / 45.0) % 8;
    }

    /** Блокирует действие, если игрок в зоне спавна. Возвращает true, если нужно отменить событие. */
    private boolean block(Player p, Location loc) {
        if (!inZone(loc) || bypass(p)) return false;

        Location s = loc.getWorld().getSpawnLocation();
        double dx = loc.getX() - s.getX();
        double dz = loc.getZ() - s.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        int need = (int) Math.ceil(radius - dist) + 1;
        if (dist < 1) {
            dx = 0;
            dz = -1;
        }
        int di = dirIndex(dx, dz);

        p.sendActionBar(LEGACY.deserialize("&b✦ Зона спавна &7— отойдите ещё на &e" + need + " &7блоков " + DIR_ARROWS[di]));

        long now = System.currentTimeMillis();
        Long last = chatTime.get(p.getUniqueId());
        if (last == null || now - last >= messageCooldownMs) {
            chatTime.put(p.getUniqueId(), now);
            String line = "&8&m                                              ";
            p.sendMessage(LEGACY.deserialize(line));
            p.sendMessage(LEGACY.deserialize("   &b&l✦ ЗОНА СПАВНА ✦"));
            p.sendMessage(LEGACY.deserialize("   &fЗдесь нельзя ставить, ломать и менять блоки —"));
            p.sendMessage(LEGACY.deserialize("   &fэто общая территория сервера &7(радиус &e" + (int) radius + " &7блоков)&f."));
            p.sendMessage(LEGACY.deserialize("   &fОтойдите ещё на &e" + need + " &fблоков &b" + DIR_ARROWS[di] + " на "
                    + DIR_NAMES[di] + "&f, и можно строить!"));
            Component btn = LEGACY.deserialize("&a&l[⇢ Выйти из зоны]")
                    .clickEvent(ClickEvent.runCommand("/outzone"))
                    .hoverEvent(HoverEvent.showText(LEGACY.deserialize("&7Перенесёт вас за границу зоны спавна")));
            p.sendMessage(Component.text("   ").append(btn).append(LEGACY.deserialize(" &7(нажмите)")));
            p.sendMessage(LEGACY.deserialize(line));
            p.playSound(p.getLocation(), "minecraft:block.note_block.chime", 0.7f, 1.2f);
        }
        return true;
    }

    // ====================== блоки ======================

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (block(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (block(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (block(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (block(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    private static boolean isContainer(Material m) {
        return m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL
                || m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER
                || m == Material.HOPPER || m == Material.DROPPER || m == Material.DISPENSER
                || m == Material.BREWING_STAND || m == Material.CRAFTER || m == Material.DECORATED_POT
                || m == Material.CHISELED_BOOKSHELF || Tag.SHULKER_BOXES.isTagged(m);
    }

    /** Предметы, которыми можно изменить блок или мир правым кликом */
    private static boolean changesWorld(Material m) {
        if (m == Material.AIR) return false;
        String n = m.name();
        return m == Material.BONE_MEAL || m == Material.FLINT_AND_STEEL || m == Material.FIRE_CHARGE
                || m == Material.ARMOR_STAND || m == Material.ITEM_FRAME || m == Material.GLOW_ITEM_FRAME
                || m == Material.PAINTING || m == Material.END_CRYSTAL || m == Material.SHEARS
                || n.endsWith("_SPAWN_EGG") || n.endsWith("_MINECART") || n.endsWith("_BOAT") || n.endsWith("_RAFT")
                || n.endsWith("_HOE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();
        Action a = e.getAction();

        if (a == Action.PHYSICAL) {
            Material t = b.getType();
            if ((t == Material.FARMLAND || t == Material.TURTLE_EGG) && block(p, b.getLocation())) e.setCancelled(true);
            return;
        }
        if (a != Action.RIGHT_CLICK_BLOCK) return;

        Material m = b.getType();
        ItemStack hand = e.getItem();
        Material hm = hand == null ? Material.AIR : hand.getType();
        boolean deny = (blockContainers && isContainer(m)) || (blockUse && m.isInteractable()) || changesWorld(hm);
        if (!deny) return;
        if (block(p, b.getLocation())) {
            e.setCancelled(true);
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if (en instanceof ItemFrame || en instanceof ArmorStand || en instanceof StorageMinecart
                || en instanceof HopperMinecart || en instanceof ChestBoat) {
            if (block(e.getPlayer(), en.getLocation())) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        Player p = null;
        if (e.getRemover() instanceof Player pl) p = pl;
        else if (e.getRemover() instanceof Projectile pr && pr.getShooter() instanceof Player sp) p = sp;
        if (p != null && block(p, e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (e.getPlayer() != null && block(e.getPlayer(), e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStandHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof ArmorStand) || !(e.getDamager() instanceof Player p)) return;
        if (block(p, e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (e.getPlayer() != null) {
            if (block(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
        } else if (worldProtect && inZone(e.getBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    // ====================== взрывы, огонь, мобы ======================

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (worldProtect) e.blockList().removeIf(b -> inZone(b.getLocation()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (worldProtect) e.blockList().removeIf(b -> inZone(b.getLocation()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (worldProtect && inZone(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMobGrief(EntityChangeBlockEvent e) {
        Entity en = e.getEntity();
        if (en instanceof Player || en instanceof FallingBlock) return;
        if (worldProtect && inZone(e.getBlock().getLocation())) e.setCancelled(true);
    }

    // ====================== вход и выход из зоны ======================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ() && from.getWorld() == to.getWorld()) return;
        Player p = e.getPlayer();
        if (bypass(p)) return;
        boolean was = inZone(from);
        boolean now = inZone(to);
        if (was == now) return;
        if (now) {
            p.sendActionBar(LEGACY.deserialize("&b✦ Вы вошли в зону спавна &7— здесь нельзя строить"));
            p.playSound(p.getLocation(), "minecraft:block.note_block.bell", 0.6f, 1.4f);
        } else {
            p.sendActionBar(LEGACY.deserialize("&a✔ Вы покинули зону спавна — теперь можно строить!"));
            p.playSound(p.getLocation(), "minecraft:entity.experience_orb.pickup", 0.8f, 1.5f);
        }
    }

    // ====================== /outzone ======================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            plugin.msg(sender, "&bЭта команда только для игроков.");
            return true;
        }
        if (!inZone(p.getLocation())) {
            plugin.msg(p, "&bВы и так за пределами зоны спавна — можно строить!");
            return true;
        }
        long now = System.currentTimeMillis();
        Long last = exitCooldown.get(p.getUniqueId());
        if (last != null && now - last < 15000) {
            plugin.msg(p, "&bПодождите ещё &e" + ((15000 - (now - last)) / 1000 + 1) + " &bсек.");
            return true;
        }
        exitCooldown.put(p.getUniqueId(), now);
        p.teleport(edgeLocation(p));
        plugin.msg(p, "&a✔ Вы за границей зоны спавна. Приятной стройки!");
        p.playSound(p.getLocation(), "minecraft:entity.enderman.teleport", 0.8f, 1.2f);
        return true;
    }

    private Location edgeLocation(Player p) {
        World w = p.getWorld();
        Location s = w.getSpawnLocation();
        double dx = p.getLocation().getX() - s.getX();
        double dz = p.getLocation().getZ() - s.getZ();
        if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) dz = -1;
        double base = Math.atan2(dz, dx);
        Location fallback = null;
        for (int i = 0; i < 12; i++) {
            double shift = Math.toRadians(((i + 1) / 2) * 25 * (i % 2 == 0 ? 1 : -1));
            double ang = base + shift;
            double x = s.getX() + Math.cos(ang) * (radius + 4);
            double z = s.getZ() + Math.sin(ang) * (radius + 4);
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            w.getChunkAt(bx >> 4, bz >> 4);
            int y = w.getHighestBlockYAt(bx, bz);
            Block ground = w.getBlockAt(bx, y, bz);
            Location l = new Location(w, bx + 0.5, y + 1, bz + 0.5, p.getLocation().getYaw(), p.getLocation().getPitch());
            if (fallback == null) fallback = l;
            if (!ground.isLiquid()) return l;
        }
        return fallback;
    }
}
