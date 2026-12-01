package com.phonecam;

import java.io.ByteArrayOutputStream;

/**
 * Работа с H.264-битстримом: MediaCodec отдаёт кадры в AVCC (length-prefixed),
 * ffmpeg ждёт Annex B (start codes). Здесь только чистая логика без Android —
 * её можно покрыть обычным JVM-тестом (см. app/test/H264Test.java).
 */
public final class H264 {

    private H264() { }

    public static final byte[] START_CODE_4 = {0, 0, 0, 1};
    public static final byte[] START_CODE_3 = {0, 0, 1};

    /** Длина start code в начале буфера: 4, 3 или 0 (тогда это AVCC). */
    public static int startCodeLen(byte[] a) {
        if (a == null) return 0;
        if (a.length >= 4 && a[0] == 0 && a[1] == 0 && a[2] == 0 && a[3] == 1) return 4;
        if (a.length >= 3 && a[0] == 0 && a[1] == 0 && a[2] == 1) return 3;
        return 0;
    }

    /** Есть ли в Annex B буфере NAL заданного типа (7 — SPS, 8 — PPS, 5 — IDR). */
    public static boolean containsNal(byte[] a, int type) {
        if (a == null) return false;
        int i = 0;
        while (i + 3 <= a.length) {
            int sc = partialStartCode(a, i);
            if (sc > 0) {
                int nal = i + sc;
                if (nal < a.length && (a[nal] & 0x1f) == type) return true;
                i = nal;
            } else {
                i++;
            }
        }
        return false;
    }

    private static int partialStartCode(byte[] a, int i) {
        if (i + 4 <= a.length && a[i] == 0 && a[i + 1] == 0 && a[i + 2] == 0 && a[i + 3] == 1) return 4;
        if (i + 3 <= a.length && a[i] == 0 && a[i + 1] == 0 && a[i + 2] == 1) return 3;
        return 0;
    }

    /**
     * Перекодирует AVCC-буфер (4 байта длины перед каждым NAL) в Annex B.
     * Возвращает null, если длины не сходятся — такой буфер лучше выбросить,
     * чем отдать ffmpeg мусор.
     */
    public static byte[] avccToAnnexB(byte[] a) {
        if (a == null || a.length < 5) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream(a.length + 16);
        int p = 0;
        while (p + 4 <= a.length) {
            long len = ((long) (a[p] & 0xff) << 24)
                    | ((a[p + 1] & 0xff) << 16)
                    | ((a[p + 2] & 0xff) << 8)
                    | (a[p + 3] & 0xff);
            p += 4;
            if (len <= 0 || p + len > a.length) return null;
            bos.write(0);
            bos.write(0);
            bos.write(0);
            bos.write(1);
            bos.write(a, p, (int) len);
            p += (int) len;
        }
        if (p != a.length) return null;
        return bos.toByteArray();
    }

    /** CSD-0/CSD-1 (SPS/PPS) в Annex B для вставки перед первым ключевым кадром. */
    public static byte[] parameterSets(byte[] csd0, byte[] csd1) {
        if (csd0 == null || csd0.length == 0) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream(csd0.length + (csd1 == null ? 0 : csd1.length) + 8);
        bos.write(0);
        bos.write(0);
        bos.write(0);
        bos.write(1);
        bos.write(csd0, 0, csd0.length);
        if (csd1 != null && csd1.length > 0) {
            bos.write(0);
            bos.write(0);
            bos.write(0);
            bos.write(1);
            bos.write(csd1, 0, csd1.length);
        }
        return bos.toByteArray();
    }

    /**
     * Гейны RGB-канала для заданной цветовой температуры (алгоритм Таннера Хелланда),
     * нормированные по зелёному: {gainR, gainB}. Для Camera2 это RggbChannelVector.
     */
    public static float[] kelvinGains(int kelvin) {
        double t = Math.max(1000, Math.min(40000, kelvin)) / 100.0;
        double r;
        double g;
        double b;
        if (t <= 66) {
            r = 255;
            g = 99.4708025861 * Math.log(t) - 161.1195681661;
            b = t <= 19 ? 0 : 138.5177312231 * Math.log(t - 10) - 305.0447927307;
        } else {
            r = 329.698727446 * Math.pow(t - 60, -0.1332047592);
            g = 288.1221695283 * Math.pow(t - 60, -0.0755148492);
            b = 255;
        }
        double rr = clamp01(r / 255.0);
        double gg = clamp01(g / 255.0);
        double bb = clamp01(b / 255.0);
        if (rr < 0.01) rr = 0.01;
        if (gg < 0.01) gg = 0.01;
        if (bb < 0.01) bb = 0.01;
        float gainR = (float) (gg / rr);
        float gainB = (float) (gg / bb);
        gainR = Math.max(0.1f, Math.min(4f, gainR));
        gainB = Math.max(0.1f, Math.min(4f, gainB));
        return new float[]{gainR, gainB};
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    /** Человекочитаемая выдержка: 33333 нс -> "1/30", 1000000 нс -> "1/1000". */
    public static String shutterLabel(long nanos) {
        if (nanos <= 0) return "—";
        long denom = Math.round(1_000_000_000.0 / nanos);
        if (denom <= 0) denom = 1;
        return "1/" + denom;
    }

    /** "8.0 Мбит/с" из 8000000. */
    public static String bitrateLabel(int bitsPerSecond) {
        double mbps = bitsPerSecond / 1_000_000.0;
        if (mbps >= 10) return Math.round(mbps) + " Мбит/с";
        return String.format(java.util.Locale.US, "%.1f Мбит/с", mbps);
    }
}
