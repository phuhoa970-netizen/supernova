package vn.supernova;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import vn.supernova.core.SupernovaCore;

/** Lớp DUY NHẤT chạm vào API Minecraft: phát hạt + âm thanh theo từng tick. */
public final class SupernovaEvent {
    private static final int MAX_PER_TICK = 900;      // chặn lượng gói tin mỗi tick
    private static final List<SupernovaEvent> ACTIVE = new ArrayList<>();

    private final ServerLevel level;
    private final Vec3 c;
    private final SupernovaCore core;
    private int tick = 0;
    private final List<SupernovaCore.Emit> buf = new ArrayList<>(2048);

    private SupernovaEvent(ServerLevel level, Vec3 c, int quality, double scale) {
        this.level = level; this.c = c;
        this.core = new SupernovaCore(System.nanoTime(), scale, quality);
    }

    public static void start(ServerLevel level, Vec3 center, int quality, double scale) {
        ACTIVE.add(new SupernovaEvent(level, center, quality, scale));
    }
    public static void stopAll() { ACTIVE.clear(); }

    public static void tickAll(MinecraftServer server) {
        for (Iterator<SupernovaEvent> it = ACTIVE.iterator(); it.hasNext(); ) {
            SupernovaEvent e = it.next();
            try {
                if (!e.step(server)) it.remove();
            } catch (Throwable t) {                   // không bao giờ làm sập server
                t.printStackTrace();
                it.remove();
            }
        }
    }

    private boolean step(MinecraftServer server) {
        if (tick >= SupernovaCore.TOTAL_TICKS) return false;
        if (tick == 0) sound(server, "minecraft:block.beacon.ambient", 4.0f, 0.5f);
        if (tick == SupernovaCore.COLLAPSE_TICKS) {
            sound(server, "minecraft:entity.generic.explode", 8.0f, 0.5f);
            sound(server, "minecraft:entity.lightning_bolt.thunder", 8.0f, 0.5f);
            sound(server, "minecraft:entity.wither.spawn", 6.0f, 0.5f);
        }
        buf.clear();
        core.tick(tick, buf);
        int stride = Math.max(1, (int) Math.ceil(buf.size() / (double) MAX_PER_TICK));
        for (int i = 0; i < buf.size(); i += stride) {
            SupernovaCore.Emit e = buf.get(i);
            double x = c.x + e.x, y = c.y + e.y, z = c.z + e.z;
            if (e.kind == SupernovaCore.Kind.SPARK) {
                level.sendParticles(ParticleTypes.END_ROD, x, y, z, 0, 0.0, 0.0, 0.0, 0.0);
            } else {
                level.sendParticles(new DustParticleOptions(e.rgb, e.size), x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
        tick++;
        return true;
    }

    private void sound(MinecraftServer server, String id, float vol, float pitch) {
        String cmd = String.format(java.util.Locale.ROOT, "playsound %s master @a %.2f %.2f %.2f %.1f %.2f",
                                   id, c.x, c.y, c.z, vol, pitch);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd);
    }
}
