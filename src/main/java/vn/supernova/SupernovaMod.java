package vn.supernova;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * /supernova                     -> nổ tại vị trí người chơi, cao 40 block phía trên
 * /supernova <quality 1-4>       -> chất lượng hạt
 * /supernova <quality> <scale>   -> kích thước (block / đơn vị, mặc định 3.0 => bán kính cuối ~35 block)
 * /supernova stop                -> dừng mọi vụ nổ
 */
public class SupernovaMod implements ModInitializer {
    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("supernova")
                            dispatcher.register(Commands.literal("supernova")
                .executes(c -> start(c.getSource(), 3, 3.0))
                .then(Commands.literal("stop").executes(c -> { SupernovaEvent.stopAll(); return 1; }))
                .executes(c -> start(c.getSource(), 3, 3.0))
                .then(Commands.literal("stop").executes(c -> { SupernovaEvent.stopAll(); return 1; }))
                .then(Commands.argument("quality", IntegerArgumentType.integer(1, 4))
                    .executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "quality"), 3.0))
                    .then(Commands.argument("scale", DoubleArgumentType.doubleArg(0.5, 6.0))
                        .executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "quality"),
                                             DoubleArgumentType.getDouble(c, "scale")))))));
        ServerTickEvents.END_SERVER_TICK.register(server -> SupernovaEvent.tickAll(server));
    }

    private static int start(CommandSourceStack src, int quality, double scale) {
        Vec3 p = src.getPosition();
        Vec3 center = new Vec3(p.x, p.y + 40.0, p.z);
        SupernovaEvent.start(src.getLevel(), center, quality, scale);
        src.sendSuccess(() -> Component.literal("Siêu tân tinh bắt đầu sụp đổ... (chất lượng " + quality + ")"), true);
        return 1;
    }
}
