package vn.supernova.core;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

/** Chạy thử toàn bộ chuỗi supernova không cần Minecraft: đếm hạt, đo thời gian, dựng ảnh mô phỏng. */
public class Harness {
    static final int W = 960, H = 540, LIFE = 22;
    public static void main(String[] a) throws Exception {
        int q = a.length > 0 ? Integer.parseInt(a[0]) : 3;
        double scale = a.length > 1 ? Double.parseDouble(a[1]) : 6.0;
        new File("/tmp/sn_java").mkdirs();
        SupernovaCore core = new SupernovaCore(12345, scale, q);
        Deque<List<SupernovaCore.Emit>> hist = new ArrayDeque<>();
        int[] shots = {20, 45, 59, 62, 70, 90, 140, 220, 330, 480};
        Set<Integer> want = new HashSet<>(); for (int s : shots) want.add(s);
        long maxPer = 0, total = 0; double t0 = System.nanoTime();
        int bad = 0;
        for (int n = 0; n < SupernovaCore.TOTAL_TICKS; n++) {
            List<SupernovaCore.Emit> em = new ArrayList<>();
            core.tick(n, em);
            for (SupernovaCore.Emit e : em)
                if (Double.isNaN(e.x + e.y + e.z) || e.rgb < 0 || e.rgb > 0xFFFFFF) bad++;
            maxPer = Math.max(maxPer, em.size()); total += em.size();
            hist.addLast(em); if (hist.size() > LIFE) hist.removeFirst();
            if (want.contains(n)) render(hist, n, core);
        }
        double ms = (System.nanoTime() - t0) / 1e6;
        System.out.printf("tick: %d | tổng điểm: %d | tối đa/tick: %d | TB/tick: %.0f | thời gian sinh: %.1f ms (%.3f ms/tick) | điểm lỗi: %d%n",
            SupernovaCore.TOTAL_TICKS, total, maxPer, total / (double) SupernovaCore.TOTAL_TICKS, ms, ms / SupernovaCore.TOTAL_TICKS, bad);
        if (bad > 0) System.exit(1);
        System.out.println("HARNESS OK");
    }
    static void render(Deque<List<SupernovaCore.Emit>> hist, int n, SupernovaCore core) throws Exception {
        float[] buf = new float[W * H * 3];
        double front = core.frontRadiusBlocks(n);
        double D = 26 + front * 1.55, yaw = 0.55 + n * 0.0006, pitch = 0.22;
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double f = 0.5 * H / Math.tan(Math.toRadians(35));
        int age = hist.size();
        int i = 0;
        for (List<SupernovaCore.Emit> em : hist) {
            double fadeK = Math.pow((i + 1) / (double) age, 0.8); i++;
            for (SupernovaCore.Emit e : em) {
                double x = e.x * cy - e.z * sy, z0 = e.x * sy + e.z * cy;
                double y = e.y * cp - z0 * sp, z = e.y * sp + z0 * cp + D;
                if (z < 1) continue;
                double px = W / 2 + x * f / z, py = H / 2 - y * f / z;
                double rad = Math.max(0.8, e.size * f / z * 0.22);
                int r = (e.rgb >> 16) & 255, g = (e.rgb >> 8) & 255, b = e.rgb & 255;
                double w = (e.kind == SupernovaCore.Kind.SPARK ? 2.2 : 0.55) * fadeK / Math.max(1, rad * rad * 0.6);
                int x0 = (int) Math.floor(px - rad), x1 = (int) Math.ceil(px + rad);
                int y0 = (int) Math.floor(py - rad), y1 = (int) Math.ceil(py + rad);
                for (int yy = Math.max(0, y0); yy <= Math.min(H - 1, y1); yy++)
                    for (int xx = Math.max(0, x0); xx <= Math.min(W - 1, x1); xx++) {
                        double d2 = (xx - px) * (xx - px) + (yy - py) * (yy - py);
                        if (d2 > rad * rad) continue;
                        int k = (yy * W + xx) * 3;
                        buf[k] += r * w / 255f; buf[k + 1] += g * w / 255f; buf[k + 2] += b * w / 255f;
                    }
            }
        }
        // bloom thô (mờ hộp 2 lần) + tone map
        float[] bl = blur(blur(buf, 6), 6);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Random rs = new Random(5);
        for (int p = 0; p < W * H; p++) {
            int rgb = 0;
            for (int c = 0; c < 3; c++) {
                double v = (buf[p * 3 + c] * 0.9 + bl[p * 3 + c] * 2.2);
                v = v * (2.51 * v + 0.03) / (v * (2.43 * v + 0.59) + 0.14);
                int iv = (int) Math.max(0, Math.min(255, v * 255));
                rgb = (rgb << 8) | iv;
            }
            // nền sao nhẹ
            if (rs.nextInt(900) == 0) rgb |= 0x909090;
            img.setRGB(p % W, p / W, rgb);
        }
        ImageIO.write(img, "png", new File(String.format("/tmp/sn_java/t%03d.png", n)));
    }
    static float[] blur(float[] s, int r) {
        float[] t = new float[s.length], o = new float[s.length];
        for (int y = 0; y < H; y++) for (int c = 0; c < 3; c++) {
            float acc = 0;
            for (int x = -r; x <= r; x++) acc += s[(y * W + Math.max(0, Math.min(W - 1, x))) * 3 + c];
            for (int x = 0; x < W; x++) {
                t[(y * W + x) * 3 + c] = acc / (2 * r + 1);
                acc += s[(y * W + Math.min(W - 1, x + r + 1)) * 3 + c] - s[(y * W + Math.max(0, x - r)) * 3 + c];
            }
        }
        for (int x = 0; x < W; x++) for (int c = 0; c < 3; c++) {
            float acc = 0;
            for (int y = -r; y <= r; y++) acc += t[(Math.max(0, Math.min(H - 1, y)) * W + x) * 3 + c];
            for (int y = 0; y < H; y++) {
                o[(y * W + x) * 3 + c] = acc / (2 * r + 1);
                acc += t[(Math.min(H - 1, y + r + 1) * W + x) * 3 + c] - t[(Math.max(0, y - r) * W + x) * 3 + c];
            }
        }
        return o;
    }
}
