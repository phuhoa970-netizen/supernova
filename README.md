# Supernova (Fabric, Minecraft Java 1.21.11)

Lệnh (cần quyền OP):
- `/supernova` – sao xuất hiện cách người chơi 40 block phía trên, sụp đổ 3 giây rồi nổ (chất lượng 3, scale 3)
- `/supernova <1-4> [scale]` – chất lượng hạt và kích thước (bán kính cuối ≈ 12 × scale block)
- `/supernova stop`

Build: `gradle build` (JDK 21) -> `build/libs/supernova-1.0.0.jar` bỏ vào `mods/` cùng Fabric API.

Kiểm tra lõi không cần Minecraft:
    javac -d out $(find src -name '*.java' | grep -v 'supernova/Supernova\(Mod\|Event\)') && java -cp out vn.supernova.core.Harness 3 6
