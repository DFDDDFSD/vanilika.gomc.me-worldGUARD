package ru.vanilika.world;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Палочка: ЛКМ по блоку — точка 1, ПКМ — точка 2 */
public class WandListener implements Listener {

    private final VanilikaWorld plugin;
    private final EditCommands commands;

    public WandListener(VanilikaWorld plugin, EditCommands commands) {
        this.plugin = plugin;
        this.commands = commands;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.isWand(p.getInventory().getItemInMainHand())) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        e.setCancelled(true);
        if (!p.hasPermission("vedit.wand")) {
            plugin.msg(p, "&cУ вас нет права &fvedit.wand");
            return;
        }
        commands.setPos(p, a == Action.LEFT_CLICK_BLOCK ? 1 : 2, b.getX(), b.getY(), b.getZ());
    }
}
