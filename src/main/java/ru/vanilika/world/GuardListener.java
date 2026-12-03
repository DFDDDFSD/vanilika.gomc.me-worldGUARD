package ru.vanilika.world;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ChestBoat;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Защита регионов: все события, управляемые флагами */
public class GuardListener implements Listener {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final VanilikaWorld plugin;
    private final RegionManager regions;

    public GuardListener(VanilikaWorld plugin) {
        this.plugin = plugin;
        this.regions = plugin.regions();
    }

    // ---------- помощники ----------

    private void deny(Player p, Location loc) {
        String msg = regions.flagValue(loc, Flag.DENY_MESSAGE);
        p.sendActionBar(LEGACY.deserialize(msg != null && !msg.isEmpty() ? msg : "&b✦ Здесь это делать нельзя — территория под защитой."));
    }

    /** true — действие запрещено (событие нужно отменить) */
    private boolean blocked(Player p, Location loc, Flag f) {
        if (regions.allowed(p, loc, f)) return false;
        deny(p, loc);
        return true;
    }

    private static boolean isContainer(Material m) {
        return m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL
                || m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER
                || m == Material.HOPPER || m == Material.DROPPER || m == Material.DISPENSER
                || m == Material.BREWING_STAND || m == Material.CRAFTER || m == Material.DECORATED_POT
                || m == Material.CHISELED_BOOKSHELF || m == Material.LECTERN || Tag.SHULKER_BOXES.isTagged(m);
    }

    private Player shooter(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player sp) return sp;
        return null;
    }

    // ---------- блоки ----------

    // ---------- защита новичков ----------

    private Statistic playStat;
    private final java.util.Map<java.util.UUID, Long> newbieMsgTime = new java.util.HashMap<>();

    /** Сколько тиков игрок отыграл на сервере (статистика Minecraft) */
    private long playedTicks(Player p) {
        if (playStat == null) {
            try {
                playStat = Statistic.valueOf("PLAY_ONE_MINUTE");
            } catch (IllegalArgumentException e) {
                playStat = Statistic.valueOf("PLAY_TIME");
            }
        }
        return p.getStatistic(playStat);
    }

    /** Блоки на спавне и в регионах с флагом newbie-lock новички трогать не могут */
    private boolean newbieLocked(Player p, Location loc, boolean placing) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("newbie.enabled", true)) return false;
        if (placing && !cfg.getBoolean("newbie.block-place", false)) return false;
        if (p.hasPermission("vguard.bypass") || p.hasPermission("vguard.newbie.bypass")) return false;

        double hours = cfg.getDouble("newbie.hours", 3.5);
        long needTicks = (long) (hours * 3600 * 20);
        long played = playedTicks(p);
        if (played >= needTicks) return false;

        boolean zone = false;
        String flag = regions.flagValue(loc, Flag.NEWBIE_LOCK);
        if (flag != null && flag.equalsIgnoreCase("allow")) zone = true;
        if (!zone) {
            java.util.List<String> worlds = cfg.getStringList("newbie.worlds");
            double radius = cfg.getDouble("newbie.spawn-radius", 100);
            if (radius > 0 && (worlds.isEmpty() || worlds.contains(loc.getWorld().getName()))) {
                Location spawn = loc.getWorld().getSpawnLocation();
                double dx = loc.getX() - spawn.getX();
                double dz = loc.getZ() - spawn.getZ();
                zone = dx * dx + dz * dz <= radius * radius;
            }
        }
        if (!zone) return false;

        long now = System.currentTimeMillis();
        Long last = newbieMsgTime.get(p.getUniqueId());
        if (last == null || now - last > 5000) {
            newbieMsgTime.put(p.getUniqueId(), now);
            long leftSec = (needTicks - played) / 20;
            p.sendMessage(LEGACY.deserialize("&b✦ Вы ещё новичок! Ломать блоки на спавне можно после &f" + hoursText(hours)
                    + " &bигры. Осталось наиграть ещё: &e" + timeText(leftSec) + "&b."));
        }
        return true;
    }

    private static String hoursText(double h) {
        return (h == Math.floor(h) ? String.valueOf((long) h) : String.valueOf(h)) + " ч";
    }

    private static String timeText(long sec) {
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        if (h > 0) return h + " ч " + m + " мин";
        if (m > 0) return m + " мин";
        return Math.max(1, sec) + " сек";
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (newbieLocked(e.getPlayer(), e.getBlock().getLocation(), false)) {
            e.setCancelled(true);
            return;
        }
        if (blocked(e.getPlayer(), e.getBlock().getLocation(), Flag.BLOCK_BREAK)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (newbieLocked(e.getPlayer(), e.getBlock().getLocation(), true)) {
            e.setCancelled(true);
            return;
        }
        if (blocked(e.getPlayer(), e.getBlock().getLocation(), Flag.BLOCK_PLACE)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (blocked(e.getPlayer(), e.getBlock().getLocation(), Flag.BLOCK_PLACE)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (blocked(e.getPlayer(), e.getBlock().getLocation(), Flag.BLOCK_BREAK)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_BLOCK && a != Action.PHYSICAL) return;
        Material m = b.getType();
        Flag f;
        if (a == Action.PHYSICAL) f = Flag.INTERACT;
        else if (isContainer(m)) f = Flag.CHEST_ACCESS;
        else if (m.isInteractable()) f = Flag.INTERACT;
        else return;
        if (blocked(e.getPlayer(), b.getLocation(), f)) {
            e.setCancelled(true);
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        Flag f;
        if (en instanceof StorageMinecart || en instanceof HopperMinecart || en instanceof ChestBoat) f = Flag.CHEST_ACCESS;
        else if (en instanceof ItemFrame || en instanceof ArmorStand) f = Flag.BUILD;
        else return;
        if (blocked(e.getPlayer(), en.getLocation(), f)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        Player p = shooter(e.getRemover());
        if (p != null && blocked(p, e.getEntity().getLocation(), Flag.BLOCK_BREAK)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (e.getPlayer() != null && blocked(e.getPlayer(), e.getEntity().getLocation(), Flag.BLOCK_PLACE)) e.setCancelled(true);
    }

    // ---------- урон ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        Player attacker = shooter(e.getDamager());
        if (attacker == null) return;
        Entity victim = e.getEntity();
        Location loc = victim.getLocation();

        if (victim instanceof Player) {
            if (!regions.state(loc, Flag.PVP, true) || !regions.state(attacker.getLocation(), Flag.PVP, true)) {
                if (attacker.hasPermission("vguard.bypass")) return;
                e.setCancelled(true);
                attacker.sendActionBar(LEGACY.deserialize("&b✦ Здесь PvP отключён."));
            }
            return;
        }
        if (victim instanceof ArmorStand || victim instanceof Animals || victim instanceof AbstractVillager) {
            if (blocked(attacker, loc, Flag.BUILD)) e.setCancelled(true);
            return;
        }
        if (!regions.state(loc, Flag.MOB_DAMAGE, true) && !attacker.hasPermission("vguard.bypass")) {
            e.setCancelled(true);
            attacker.sendActionBar(LEGACY.deserialize("&b✦ Здесь нельзя бить мобов."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Location loc = p.getLocation();
        if (regions.flagValue(loc, Flag.INVINCIBLE) != null && regions.state(loc, Flag.INVINCIBLE, false)) {
            e.setCancelled(true);
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && !regions.state(loc, Flag.FALL_DAMAGE, true)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getFoodLevel() < p.getFoodLevel() && !regions.state(p.getLocation(), Flag.HUNGER, true)) e.setCancelled(true);
    }

    // ---------- взрывы, огонь, жидкости ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        Entity en = e.getEntity();
        Flag f = en instanceof Creeper ? Flag.CREEPER_EXPLOSION
                : (en instanceof TNTPrimed || en instanceof ExplosiveMinecart) ? Flag.TNT : Flag.OTHER_EXPLOSION;
        e.blockList().removeIf(b -> !regions.state(b.getLocation(), f, true));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> !regions.state(b.getLocation(), Flag.OTHER_EXPLOSION, true));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (!regions.state(e.getBlock().getLocation(), Flag.FIRE_SPREAD, true)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        Location loc = e.getBlock().getLocation();
        BlockIgniteEvent.IgniteCause c = e.getCause();
        if (c == BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL || c == BlockIgniteEvent.IgniteCause.FIREBALL) {
            if (e.getPlayer() != null && blocked(e.getPlayer(), loc, Flag.BLOCK_PLACE)) e.setCancelled(true);
        } else if (c == BlockIgniteEvent.IgniteCause.LAVA) {
            if (!regions.state(loc, Flag.LAVA_FIRE, true)) e.setCancelled(true);
        } else if (c == BlockIgniteEvent.IgniteCause.SPREAD) {
            if (!regions.state(loc, Flag.FIRE_SPREAD, true)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        Material m = e.getBlock().getType();
        Location to = e.getToBlock().getLocation();
        if (m == Material.LAVA && !regions.state(to, Flag.LAVA_FLOW, true)) e.setCancelled(true);
        else if (m == Material.WATER && !regions.state(to, Flag.WATER_FLOW, true)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeaves(LeavesDecayEvent e) {
        if (!regions.state(e.getBlock().getLocation(), Flag.LEAF_DECAY, true)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        boolean natural = r == CreatureSpawnEvent.SpawnReason.NATURAL || r == CreatureSpawnEvent.SpawnReason.SPAWNER
                || r == CreatureSpawnEvent.SpawnReason.REINFORCEMENTS || r == CreatureSpawnEvent.SpawnReason.JOCKEY
                || r == CreatureSpawnEvent.SpawnReason.RAID || r == CreatureSpawnEvent.SpawnReason.PATROL
                || r == CreatureSpawnEvent.SpawnReason.VILLAGE_INVASION || r == CreatureSpawnEvent.SpawnReason.TRAP;
        if (natural && !regions.state(e.getLocation(), Flag.MOB_SPAWNING, true)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobGrief(EntityChangeBlockEvent e) {
        Entity en = e.getEntity();
        if (en instanceof Player || en instanceof FallingBlock) return;
        if (!regions.state(e.getBlock().getLocation(), Flag.MOB_GRIEFING, true)) e.setCancelled(true);
    }

    // ---------- поршни ----------

    private boolean crosses(Block piston, Block target) {
        List<Region> a = regions.at(piston.getLocation());
        List<Region> b = regions.at(target.getLocation());
        if (b.isEmpty()) return false;
        Set<String> ia = new HashSet<>();
        for (Region r : a) ia.add(r.id);
        for (Region r : b) if (!ia.contains(r.id)) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) {
            if (crosses(e.getBlock(), b.getRelative(e.getDirection()))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) {
            if (crosses(e.getBlock(), b)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    // ---------- предметы, команды, телепорты ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (!regions.state(e.getPlayer().getLocation(), Flag.ITEM_DROP, true) && !e.getPlayer().hasPermission("vguard.bypass")) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(LEGACY.deserialize("&b✦ Выбрасывать предметы здесь нельзя."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!regions.state(p.getLocation(), Flag.ITEM_PICKUP, true) && !p.hasPermission("vguard.bypass")) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission("vguard.bypass")) return;
        String list = regions.flagValue(p.getLocation(), Flag.BLOCKED_CMDS);
        if (list == null || list.isEmpty()) return;
        String cmd = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (cmd.contains(":")) cmd = cmd.substring(cmd.indexOf(':') + 1);
        for (String blocked : list.split(",")) {
            if (blocked.trim().equalsIgnoreCase(cmd)) {
                e.setCancelled(true);
                deny(p, p.getLocation());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        Location to = e.getTo();
        if (p.hasPermission("vguard.bypass")) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL && !regions.state(to, Flag.ENDERPEARL, true)) {
            e.setCancelled(true);
            deny(p, to);
            return;
        }
        if (regions.denies(p, regions.at(to), Flag.ENTRY)) {
            e.setCancelled(true);
            deny(p, to);
        }
    }

    // ---------- вход, выход, приветствия ----------

    private void send(Player p, String text) {
        if (text != null && !text.isEmpty()) p.sendMessage(LEGACY.deserialize(text));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ() && from.getWorld() == to.getWorld()) return;

        Player p = e.getPlayer();
        List<Region> before = regions.at(from);
        List<Region> after = regions.at(to);
        Set<String> beforeIds = new HashSet<>();
        Set<String> afterIds = new HashSet<>();
        for (Region r : before) beforeIds.add(r.id);
        for (Region r : after) afterIds.add(r.id);
        if (beforeIds.equals(afterIds)) return;

        List<Region> left = before.stream().filter(r -> !afterIds.contains(r.id)).toList();
        List<Region> entered = after.stream().filter(r -> !beforeIds.contains(r.id)).toList();

        if (regions.denies(p, left, Flag.EXIT)) {
            e.setCancelled(true);
            deny(p, from);
            return;
        }
        if (regions.denies(p, entered, Flag.ENTRY)) {
            e.setCancelled(true);
            deny(p, to);
            return;
        }
        for (Region r : left) send(p, r.flags.get(Flag.FAREWELL.id));
        for (Region r : entered) send(p, r.flags.get(Flag.GREETING.id));
    }
}
