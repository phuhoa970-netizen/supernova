package vn.supernova.core;

import java.util.List;
import java.util.Random;

/**
 * Lõi hiệu ứng siêu tân tinh (Java thuần, không phụ thuộc Minecraft) - port từ supernova.py.
 * Mỗi tick (20 tps) sinh ra danh sách điểm sáng (Emit) quanh gốc (0,0,0), đơn vị: block.
 */
public final class SupernovaCore {
    public static final int TPS = 20;
    public static final int COLLAPSE_TICKS = 60;      // 3 giây sụp đổ
    public static final int TOTAL_TICKS = COLLAPSE_TICKS + 20 * 24;
    static final double VMAX = 2.0, TD = 6.0;

    public enum Kind { DUST, SPARK }                   // DUST: hạt màu; SPARK: hạt sáng trắng (END_ROD)

    public static final class Emit {
        public double x, y, z; public int rgb; public float size; public Kind kind;
        Emit(double x, double y, double z, int rgb, float size, Kind k) {
            this.x = x; this.y = y; this.z = z; this.rgb = rgb; this.size = size; this.kind = k;
        }
    }

    static final double[][] PALETTE = {
        {1.00, 0.17, 0.12}, {0.12, 1.00, 0.72}, {0.82, 0.30, 1.00},
        {0.30, 0.52, 1.00}, {1.00, 0.60, 0.14}, {1.00, 0.32, 0.62}};
    static final double[] PAL_P = {0.42, 0.22, 0.05, 0.11, 0.15, 0.05};
    static final double[] HOT = {0.62, 0.80, 1.00};

    final double scale;        // block / đơn vị mô phỏng
    final int quality;         // 1..4
    final double pf;           // hệ số số lượng hạt
    // tập dữ liệu vụ nổ
    final int nClump = 360;
    final double[][] cdir = new double[nClump][];
    final double[] cv = new double[nClump], cInvTau = new double[nClump], cInvDecay = new double[nClump];
    final double[][] cCol = new double[nClump][];
    final double[] cSize = new double[nClump];
    final int nFil, filLen = 90;
    final double[][][] fil;
    final double[][] filCol;
    final double[][] shell;
    final double[][] jet; final double[] jetT0, jetV;
    final double[][] fb;
    final double[][] pwn;
    final double[] star;       // hướng trục jet
    final Random rng;

    public SupernovaCore(long seed, double scale, int quality) {
        this.scale = scale;
        this.quality = Math.max(1, Math.min(4, quality));
        this.pf = new double[]{0, 0.35, 0.6, 0.85, 1.0}[this.quality];
        rng = new Random(seed);
        // chùm khí (clump) có hướng + tốc độ + màu
        for (int i = 0; i < nClump; i++) {
            cdir[i] = randUnit();
            double vlo = 0.35 + rng.nextDouble() * 0.95, vhi = vlo + 0.25 + rng.nextDouble() * 0.55;
            cv[i] = Math.min(VMAX, vlo + (vhi - vlo) * Math.pow(rng.nextDouble(), 0.8));
            double vn = cv[i] / VMAX;
            cInvTau[i] = 1.0 / (1.4 + 5.5 * Math.pow(vn, 1.3));
            cInvDecay[i] = 1.0 / (1.0 + 2.4 * vn);
            int p = pick(PAL_P); double j = 0.75 + 0.5 * rng.nextDouble();
            cCol[i] = new double[]{PALETTE[p][0] * j, PALETTE[p][1] * j, PALETTE[p][2] * j};
            cSize[i] = Math.exp(rng.nextGaussian() * 0.45);
        }
        // vỏ sóng xung kích gồ ghề
        shell = new double[6000][];
        for (int i = 0; i < shell.length; i++) {
            double[] d = randUnit();
            double rip = 0.035 * (Math.sin(d[0] * 5.7 + 1) + Math.sin(d[1] * 8.1 + 2) + Math.sin(d[2] * 6.3 + 3));
            double k = 1 + rip + 0.012 * rng.nextGaussian();
            shell[i] = new double[]{d[0] * k, d[1] * k, d[2] * k};
        }
        // sợi khí kiểu tinh vân Con Cua (random walk có quán tính)
        nFil = 260;
        fil = new double[nFil][filLen][3];
        filCol = new double[nFil][];
        double[] pp = {0.50, 0.24, 0.02, 0.10, 0.10, 0.04};
        for (int s = 0; s < nFil; s++) {
            double[] d0 = randUnit(); double r0 = 0.30 + 0.70 * rng.nextDouble();
            double[] pos = {d0[0] * r0, d0[1] * r0, d0[2] * r0};
            double[] vel = cross(d0, randUnit()); norm(vel);
            for (int k = 0; k < filLen; k++) {
                double[] ru = randUnit();
                for (int a = 0; a < 3; a++) vel[a] = 0.90 * vel[a] + 0.10 * ru[a];
                norm(vel);
                for (int a = 0; a < 3; a++) pos[a] += vel[a] * 0.0120;
                double n = Math.sqrt(pos[0]*pos[0] + pos[1]*pos[1] + pos[2]*pos[2]);
                double m = Math.min(n, 1.04) / Math.max(n, 1e-6);
                fil[s][k] = new double[]{pos[0] * m, pos[1] * m, pos[2] * m};
            }
            int p = pick(pp); double j = 0.8 + 0.4 * rng.nextDouble();
            filCol[s] = new double[]{PALETTE[p][0] * j, PALETTE[p][1] * j, PALETTE[p][2] * j};
        }
        // tia phản lực hai cực
        star = new double[]{0.25, 1.0, 0.15}; norm(star);
        jet = new double[700][]; jetT0 = new double[jet.length]; jetV = new double[jet.length];
        for (int i = 0; i < jet.length; i++) {
            double sg = rng.nextBoolean() ? 1 : -1, sp = 0.04 + 0.06 * rng.nextDouble();
            double[] d = {sg * star[0] + rng.nextGaussian() * sp, sg * star[1] + rng.nextGaussian() * sp,
                          sg * star[2] + rng.nextGaussian() * sp};
            norm(d); jet[i] = d; jetT0[i] = rng.nextDouble() * 2.2; jetV[i] = 4.5 + 2.5 * rng.nextDouble();
        }
        fb = new double[1500][]; pwn = new double[1200][];
        for (int i = 0; i < fb.length; i++) fb[i] = new double[]{rng.nextGaussian() * .45, rng.nextGaussian() * .45, rng.nextGaussian() * .45};
        for (int i = 0; i < pwn.length; i++) pwn[i] = new double[]{rng.nextGaussian() * .6, rng.nextGaussian() * .38, rng.nextGaussian() * .6};
    }

    // ------------------------------------------------------------------ tick
    /** Sinh điểm sáng cho tick thứ n (0 = bắt đầu sụp đổ). */
    public void tick(int n, List<Emit> out) {
        if (n < COLLAPSE_TICKS) collapse(n, out);
        else explosion((n - COLLAPSE_TICKS) / (double) TPS, n - COLLAPSE_TICKS, out);
    }

    private void collapse(int n, List<Emit> out) {
        double u = n / (double) COLLAPSE_TICKS;
        double sc = 1.0 - 0.85 * Math.pow(u, 2.6);
        double R = 1.0 * scale * sc;
        double heat = Math.min(0.75, Math.pow(u, 2.0));
        int cnt = (int) ((160 + 120 * u) * pf);
        double spin = n * (0.12 + 2.0 * u * u) * 0.35;
        for (int i = 0; i < cnt; i++) {
            double[] d = randUnit();
            // đối lưu: hạt nhấp nháy sáng/tối theo nhiễu 3D
            double g = 0.5 + 0.5 * Math.sin(d[0] * 9 + spin) * Math.sin(d[1] * 11 - spin * 0.7) * Math.sin(d[2] * 8 + n * 0.3);
            double b = 0.40 + 0.45 * g;
            double[] c = lerp(new double[]{1.0, 0.45 + 0.4 * g, 0.08 + 0.2 * g}, new double[]{0.75, 0.88, 1.0}, heat);
            out.add(new Emit(d[0] * R, d[1] * R, d[2] * R, rgb(c, b), 1.4f, Kind.DUST));
        }
        // corona / tai lửa bắn ra
        int cor = (int) (60 * pf);
        for (int i = 0; i < cor; i++) {
            double[] d = randUnit(); double r = R * (1.05 + 0.5 * Math.pow(rng.nextDouble(), 2) * (1 + u));
            double[] c = lerp(new double[]{1.0, 0.55, 0.12}, new double[]{0.7, 0.85, 1.0}, heat);
            out.add(new Emit(d[0] * r, d[1] * r, d[2] * r, rgb(c, 0.8), 1.0f, Kind.DUST));
        }
        if (u > 0.55) {                                  // lõi trắng-xanh sáng dần
            double k = (u - 0.55) / 0.45; int m = (int) (10 * k * k * k * pf) + 1;
            for (int i = 0; i < m; i++)
                out.add(new Emit(rng.nextGaussian() * 0.04 * scale, rng.nextGaussian() * 0.04 * scale,
                                 rng.nextGaussian() * 0.04 * scale, 0xCCE0FF, 1f, Kind.SPARK));
        }
    }

    private void explosion(double et, int ei, List<Emit> out) {
        double F = VMAX * TD * (1 - Math.exp(-et / TD));
        double decay = (ei % 2 == 0 || et < 8) ? 1.0 : 0.0;     // giảm tải khi vụ nổ nguội
        // ---------- chùm khí phóng ra (lõi của vụ nổ)
        if (decay > 0) {
            int per = (int) Math.max(1, Math.round(pf * (et < 8 ? 2 : 1)));
            for (int i = 0; i < nClump; i++) {
                for (int q = 0; q < per; q++) {
                    double sig = 0.02 + 0.03 * rng.nextDouble();
                    double rad = 0.06 + cv[i] * TD * (1 - Math.exp(-et / TD));
                    double[] d = {cdir[i][0] + rng.nextGaussian() * sig, cdir[i][1] + rng.nextGaussian() * sig,
                                  cdir[i][2] + rng.nextGaussian() * sig};
                    norm(d);
                    double k = 1 - Math.exp(-Math.max(et - 0.08, 0) * cInvTau[i]);
                    double[] c = {HOT[0] * (1 - k) + cCol[i][0] * k, HOT[1] * (1 - k) + cCol[i][1] * k,
                                  HOT[2] * (1 - k) + cCol[i][2] * k};
                    double br = cSize[i] * (0.55 * Math.exp(-et / 140) + 3.0 * Math.exp(-et * cInvDecay[i]));
                    out.add(new Emit(d[0] * rad * scale, d[1] * rad * scale, d[2] * rad * scale,
                                     rgb(c, Math.min(1.0, 0.35 + 0.4 * br)), (float) Math.min(3.0, 1.0 + 0.5 * br), Kind.DUST));
                }
            }
        }
        // ---------- vỏ sóng xung kích xanh-trắng
        int ns = (int) ((et < 12 ? 140 : 50) * pf * decay);
        double wv = 0.95 * Math.exp(-et / 5.5) + 0.25 * Math.exp(-et / 120.0);
        for (int i = 0; i < ns; i++) {
            double[] s = shell[rng.nextInt(shell.length)];
            double Rf = (F * 1.04 + 0.1) * scale;
            out.add(new Emit(s[0] * Rf, s[1] * Rf, s[2] * Rf, rgb(new double[]{0.55, 0.78, 1.0}, Math.min(1, 0.3 + 0.7 * wv)),
                             1.6f, Kind.DUST));
        }
        // ---------- sợi khí (filament)
        double ramp = smooth(0.5, 3.5, et);
        if (ramp > 0 && decay > 0) {
            int cnt = (int) (170 * pf);
            double kk = smooth(0.5, 4.0, et);
            for (int i = 0; i < cnt; i++) {
                int s = rng.nextInt(nFil), k = rng.nextInt(filLen);
                double[] b = fil[s][k];
                double w = 0.012 * Math.sin(b[0] * 9 + et * 0.3);
                double R = (F + 0.15) * scale;
                double[] c = {HOT[0] * (1 - kk) + filCol[s][0] * kk, HOT[1] * (1 - kk) + filCol[s][1] * kk,
                              HOT[2] * (1 - kk) + filCol[s][2] * kk};
                double taper = Math.pow(Math.sin(Math.max(0.05, k / (double) filLen) * Math.PI), 0.6);
                out.add(new Emit((b[0] + w) * R, (b[1] + w) * R, (b[2] + w) * R,
                                 rgb(c, Math.min(1, 0.55 * ramp * taper + 0.25)), 1.2f, Kind.DUST));
            }
        }
        // ---------- tia phản lực hai cực
        if (et < 9 && ei % 1 == 0) {
            int cnt = (int) (45 * pf);
            for (int c = 0; c < cnt; c++) {
                int i = rng.nextInt(jet.length); double age = et - jetT0[i];
                if (age <= 0) continue;
                double rj = jetV[i] * 3.0 * (1 - Math.exp(-age / 3.0)) * scale;
                out.add(new Emit(jet[i][0] * rj, jet[i][1] * rj, jet[i][2] * rj, 0xB3D9FF, 1.0f, Kind.DUST));
            }
        }
        // ---------- quả cầu lửa (đầu vụ nổ)
        if (et < 4.0) {
            int cnt = (int) (160 * pf * Math.exp(-et / 1.6));
            double rf = (0.25 + 3.2 * (1 - Math.exp(-et / 0.9))) * scale;
            double kc = smooth(0, 3.0, et);
            double[] c = {1.0, 0.95 * (1 - kc) + 0.45 * kc, 0.90 * (1 - kc) + 0.12 * kc};
            for (int i = 0; i < cnt; i++) {
                double[] b = fb[rng.nextInt(fb.length)];
                out.add(new Emit(b[0] * rf, b[1] * rf, b[2] * rf, rgb(c, 1.0), 2.4f, Kind.DUST));
            }
        }
        // ---------- sao neutron + tinh vân gió pulsar
        double fade = smooth(0.15, 1.2, et);
        if (fade > 0) {
            int m = 4;
            for (int i = 0; i < m; i++)
                out.add(new Emit(rng.nextGaussian() * 0.05 * scale, rng.nextGaussian() * 0.05 * scale,
                                 rng.nextGaussian() * 0.05 * scale, 0xCCE6FF, 1f, Kind.SPARK));
            double fw = smooth(1.2, 4.0, et);
            if (fw > 0 && decay > 0) {
                int cnt = (int) (70 * pf);
                double rp = (0.5 + 1.5 * (1 - Math.exp(-et / 8.0))) * scale;
                for (int i = 0; i < cnt; i++) {
                    double[] b = pwn[rng.nextInt(pwn.length)];
                    double w = 1 + 0.15 * Math.sin(b[0] * 6 + et * 0.5);
                    out.add(new Emit(b[0] * rp * w, b[1] * rp * w, b[2] * rp * w, rgb(new double[]{0.55, 0.72, 1.0}, 0.45 * fw), 1.3f, Kind.DUST));
                }
            }
        }
    }

    // ------------------------------------------------------------ tiện ích
    public double flash(int n) {                         // độ chớp sáng 0..1 (dùng cho hiệu ứng mù/âm thanh)
        if (n < COLLAPSE_TICKS) return 0.55 * Math.pow(n / (double) COLLAPSE_TICKS, 14);
        return Math.exp(-(n - COLLAPSE_TICKS) / TPS / 0.40);
    }
    public double frontRadiusBlocks(int n) {
        if (n < COLLAPSE_TICKS) return 0;
        double et = (n - COLLAPSE_TICKS) / (double) TPS;
        return VMAX * TD * (1 - Math.exp(-et / TD)) * scale;
    }
    static int rgb(double[] c, double b) {
        int r = clamp(c[0] * b), g = clamp(c[1] * b), bl = clamp(c[2] * b);
        return (r << 16) | (g << 8) | bl;
    }
    static int clamp(double v) { return (int) Math.max(0, Math.min(255, Math.round(v * 255))); }
    static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t);
    }
    static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }
    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]};
    }
    static void norm(double[] v) {
        double n = Math.sqrt(v[0]*v[0] + v[1]*v[1] + v[2]*v[2]) + 1e-12; v[0] /= n; v[1] /= n; v[2] /= n;
    }
    double[] randUnit() { double[] v = {rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian()}; norm(v); return v; }
    int pick(double[] p) { double r = rng.nextDouble(), a = 0; for (int i = 0; i < p.length; i++) { a += p[i]; if (r < a) return i; } return p.length - 1; }
}
