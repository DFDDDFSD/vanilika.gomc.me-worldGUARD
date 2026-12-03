package ru.vanilika.world;

/** Флаги регионов. membership=true: по умолчанию действие разрешено только владельцам и участникам региона. */
public enum Flag {
    BUILD("build", false, true, "Ставить и ломать блоки"),
    BLOCK_BREAK("block-break", false, true, "Только ломать блоки (приоритетнее build)"),
    BLOCK_PLACE("block-place", false, true, "Только ставить блоки (приоритетнее build)"),
    INTERACT("interact", false, true, "Двери, кнопки, рычаги, плиты"),
    CHEST_ACCESS("chest-access", false, true, "Сундуки, бочки, печи, шалкеры"),
    PVP("pvp", false, false, "Урон между игроками"),
    MOB_DAMAGE("mob-damage", false, false, "Игроки наносят урон мобам"),
    MOB_SPAWNING("mob-spawning", false, false, "Появление мобов"),
    MOB_GRIEFING("mob-griefing", false, false, "Мобы меняют блоки (эндермены и т.п.)"),
    INVINCIBLE("invincible", false, false, "Игроки не получают урон (allow = бессмертие)"),
    FALL_DAMAGE("fall-damage", false, false, "Урон от падения"),
    HUNGER("hunger", false, false, "Голод"),
    CREEPER_EXPLOSION("creeper-explosion", false, false, "Взрывы криперов ломают блоки"),
    TNT("tnt", false, false, "Взрывы TNT ломают блоки"),
    OTHER_EXPLOSION("other-explosion", false, false, "Остальные взрывы ломают блоки"),
    FIRE_SPREAD("fire-spread", false, false, "Распространение и горение огня"),
    LAVA_FIRE("lava-fire", false, false, "Лава поджигает блоки"),
    LAVA_FLOW("lava-flow", false, false, "Растекание лавы"),
    WATER_FLOW("water-flow", false, false, "Растекание воды"),
    LEAF_DECAY("leaf-decay", false, false, "Опадание листвы"),
    ENDERPEARL("enderpearl", false, false, "Телепорт жемчугом Края"),
    ITEM_DROP("item-drop", false, false, "Выбрасывать предметы"),
    ITEM_PICKUP("item-pickup", false, false, "Подбирать предметы"),
    NEWBIE_LOCK("newbie-lock", false, false, "Новички не могут ломать блоки (allow = включено)"),
    ENTRY("entry", false, false, "Вход в регион (deny — только участникам)"),
    EXIT("exit", false, false, "Выход из региона (deny — только участникам)"),
    GREETING("greeting", true, false, "Сообщение при входе"),
    FAREWELL("farewell", true, false, "Сообщение при выходе"),
    DENY_MESSAGE("deny-message", true, false, "Сообщение при запрете действия"),
    BLOCKED_CMDS("blocked-cmds", true, false, "Запрещённые команды через запятую (например home,tpa)");

    public final String id;
    public final boolean string;
    public final boolean membership;
    public final String description;

    Flag(String id, boolean string, boolean membership, String description) {
        this.id = id;
        this.string = string;
        this.membership = membership;
        this.description = description;
    }

    public static Flag byId(String s) {
        if (s == null) return null;
        for (Flag f : values()) if (f.id.equalsIgnoreCase(s)) return f;
        return null;
    }
}
