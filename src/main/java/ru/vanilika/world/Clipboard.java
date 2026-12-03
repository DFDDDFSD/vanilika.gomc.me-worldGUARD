package ru.vanilika.world;

import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;

/** Буфер обмена: блоки и смещение угла относительно точки, где игрок сделал //copy */
public class Clipboard {

    public int sx, sy, sz;
    public int offX, offY, offZ;
    public BlockData[] data;

    public int idx(int x, int y, int z) {
        return (y * sz + z) * sx + x;
    }

    public static Clipboard copy(World w, Box b, int ox, int oy, int oz) {
        Clipboard c = new Clipboard();
        c.sx = b.maxX() - b.minX() + 1;
        c.sy = b.maxY() - b.minY() + 1;
        c.sz = b.maxZ() - b.minZ() + 1;
        c.offX = b.minX() - ox;
        c.offY = b.minY() - oy;
        c.offZ = b.minZ() - oz;
        c.data = new BlockData[c.sx * c.sy * c.sz];
        for (int y = 0; y < c.sy; y++) {
            for (int z = 0; z < c.sz; z++) {
                for (int x = 0; x < c.sx; x++) {
                    c.data[c.idx(x, y, z)] = w.getBlockAt(b.minX() + x, b.minY() + y, b.minZ() + z).getBlockData();
                }
            }
        }
        return c;
    }

    /** Поворот на 90° по часовой стрелке (вид сверху) вокруг точки копирования */
    public void rotate90() {
        BlockData[] nd = new BlockData[data.length];
        int nsx = sz;
        int nsz = sx;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    BlockData d = data[idx(x, y, z)];
                    d.rotate(StructureRotation.CLOCKWISE_90);
                    int nx = sz - 1 - z;
                    int nz = x;
                    nd[(y * nsz + nz) * nsx + nx] = d;
                }
            }
        }
        int newOffX = -(offZ + sz - 1);
        int newOffZ = offX;
        data = nd;
        sx = nsx;
        sz = nsz;
        offX = newOffX;
        offZ = newOffZ;
    }

    /** Отражение по оси: 'x' (запад-восток), 'z' (север-юг), 'y' (вверх-вниз) */
    public void flip(char axis) {
        BlockData[] nd = new BlockData[data.length];
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    BlockData d = data[idx(x, y, z)];
                    int nx = x, ny = y, nz = z;
                    if (axis == 'x') {
                        nx = sx - 1 - x;
                        d.mirror(Mirror.FRONT_BACK);
                    } else if (axis == 'z') {
                        nz = sz - 1 - z;
                        d.mirror(Mirror.LEFT_RIGHT);
                    } else {
                        ny = sy - 1 - y;
                    }
                    nd[idx(nx, ny, nz)] = d;
                }
            }
        }
        data = nd;
        if (axis == 'x') offX = -(offX + sx - 1);
        else if (axis == 'z') offZ = -(offZ + sz - 1);
        else offY = -(offY + sy - 1);
    }
}
