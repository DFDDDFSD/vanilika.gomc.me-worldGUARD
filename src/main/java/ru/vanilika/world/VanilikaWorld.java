package ru.vanilika.world;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Vanilika World: редактор мира (как WorldEdit) и регионы с флагами (как WorldGuard) в одном плагине. Права — через LuckPerms. */
public class VanilikaWorld extends JavaPlugin {

    public static final String PREFIX = "&d✦ &fVanilika World &8» &r";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private RegionManager regions;
    private EditManager edit;
    private SpawnProtection spawn;
    private NamespacedKey wandKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        wandKey = new NamespacedKey(this, "wand");

        regions = new RegionManager(this);
        regions.load();
        edit = new EditManager(this);

        EditCommands ec = new EditCommands(this);
        for (String name : EditCommands.NAMES) bind("/" + name, ec);
        bind("ve", ec);
        RegionCommands rc = new RegionCommands(this);
        bind("rg", rc);

        spawn = new SpawnProtection(this);
        getServer().getPluginManager().registerEvents(spawn, this);
        bind("outzone", spawn);
        getServer().getPluginManager().registerEvents(new GuardListener(this), this);
        getServer().getPluginManager().registerEvents(new WandListener(this, ec), this);

        Bukkit.getScheduler().runTaskTimer(this, () -> edit.tick(), 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, () -> regions.save(), 6000L, 6000L);

        if (getServer().getPluginManager().getPlugin("LuckPerms") != null) {
            getLogger().info("LuckPerms найден: права vedit.*, vguard.*, лимиты и группы в регионах (g:группа) работают.");
        } else {
            getLogger().info("LuckPerms не найден: используются обычные права Bukkit (op).");
        }
        getLogger().info("Vanilika World: регионов загружено в " + regionWorlds() + " мирах.");
    }

    private int regionWorlds() {
        int n = 0;
        for (var w : Bukkit.getWorlds()) if (!regions.inWorld(w.getName()).isEmpty()) n++;
        return n;
    }

    private void bind(String name, Object executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("Команда " + name + " не зарегистрирована (используйте /ve <команда>).");
            return;
        }
        cmd.setExecutor((org.bukkit.command.CommandExecutor) executor);
        if (executor instanceof org.bukkit.command.TabCompleter tc) cmd.setTabCompleter(tc);
    }

    @Override
    public void onDisable() {
        if (regions != null) regions.save();
    }

    public RegionManager regions() {
        return regions;
    }

    public EditManager edit() {
        return edit;
    }

    public SpawnProtection spawn() {
        return spawn;
    }

    public void msg(CommandSender to, String text) {
        to.sendMessage(LEGACY.deserialize(PREFIX + text));
    }

    // ---------- палочка ----------

    public ItemStack wandItem() {
        Material m = Material.matchMaterial(getConfig().getString("wand-item", "WOODEN_AXE"));
        ItemStack it = new ItemStack(m == null ? Material.WOODEN_AXE : m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(LEGACY.deserialize("&d✦ &fПалочка Vanilika").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(java.util.List.of(
                Component.text("ЛКМ по блоку — точка 1").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                Component.text("ПКМ по блоку — точка 2").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    public boolean isWand(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }
}
