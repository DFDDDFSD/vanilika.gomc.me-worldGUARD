package ru.vanilika.world;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

/** Числовые лимиты из прав LuckPerms: например vedit.limit.blocks.200000 */
public final class Perms {

    private Perms() {
    }

    public static int limit(Player p, String prefix, int def) {
        int best = -1;
        for (PermissionAttachmentInfo info : p.getEffectivePermissions()) {
            if (!info.getValue()) continue;
            String perm = info.getPermission();
            if (!perm.startsWith(prefix)) continue;
            String rest = perm.substring(prefix.length());
            if (rest.equals("unlimited")) return Integer.MAX_VALUE;
            try {
                best = Math.max(best, Integer.parseInt(rest));
            } catch (NumberFormatException ignored) {
            }
        }
        return best >= 0 ? best : def;
    }
}
