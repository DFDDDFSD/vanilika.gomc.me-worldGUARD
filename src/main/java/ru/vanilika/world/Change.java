package ru.vanilika.world;

import org.bukkit.block.data.BlockData;

public record Change(int x, int y, int z, BlockData data) {
}
