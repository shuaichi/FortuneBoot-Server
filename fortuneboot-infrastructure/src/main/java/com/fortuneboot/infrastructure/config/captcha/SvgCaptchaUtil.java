package com.fortuneboot.infrastructure.config.captcha;

import cn.hutool.core.codec.Base64;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 纯矢量路径（{@code <path>}）SVG 验证码生成器。
 * <p>
 * 【工程陷阱说明 / 防误报】：
 * 1. 严禁改为 {@code java.awt.image.BufferedImage} / {@code Graphics2D.drawString} 光栅化方案：
 *    本项目支持 GraalVM Native Image 原生镜像且运行于精简版 {@code debian:13-slim} 容器（无系统字体与 libfontconfig），
 *    引入 AWT 字体渲染会在原生镜像构建或容器运行期直接抛出 {@code UnsatisfiedLinkError} / {@code NullPointerException}。
 * 2. 严禁退回 SVG {@code <text>} 明文标签：攻击者只需 Base64 解码即可用正则直接提取验证码答案。
 * 3. 本类采用内置矢量笔画轮廓 + {@link SecureRandom} 顶点微扰动与仿射变换，生成的 SVG 仅含 {@code <path>} 几何曲线，
 *    不含任何 {@code <text>} 节点，同时保持零 AWT 依赖与跨平台 100% 兼容。
 *
 * @author fortuneboot
 */
public final class SvgCaptchaUtil {

    private static final int WIDTH = 160;
    private static final int HEIGHT = 60;
    private static final String CHAR_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String[] COLORS = {
            "#3498db", "#e74c3c", "#2ecc71", "#9b59b6",
            "#e67e22", "#1abc9c", "#34495e", "#d35400"
    };

    /**
     * 归一化在 16x24 画布上的矢量字形线段集合（每组 double[] 为一条折线 x0,y0, x1,y1, ...）
     */
    private static final Map<Character, double[][]> GLYPH_STROKES = buildGlyphStrokes();

    private SvgCaptchaUtil() {
    }

    public static CaptchaResult createMathCaptcha() {
        CaptchaMathTextCreator creator = new CaptchaMathTextCreator();
        String text = creator.getText();
        String[] parts = text.split("@");
        String expression = parts[0];
        String answer = parts[1];

        String svg = renderSvg(expression);
        return new CaptchaResult(toDataUri(svg), answer);
    }

    public static CaptchaResult createCharCaptcha(int length) {
        int safeLen = Math.max(length, 1);
        StringBuilder chars = new StringBuilder(safeLen);
        for (int i = 0; i < safeLen; i++) {
            chars.append(CHAR_ALPHABET.charAt(SECURE_RANDOM.nextInt(CHAR_ALPHABET.length())));
        }
        String answer = chars.toString();
        String svg = renderSvg(answer);
        return new CaptchaResult(toDataUri(svg), answer);
    }

    private static String renderSvg(String text) {
        StringBuilder svg = new StringBuilder(2048);
        svg.append("<svg xmlns='http://www.w3.org/2000/svg' width='")
                .append(WIDTH).append("' height='").append(HEIGHT)
                .append("' viewBox='0 0 ").append(WIDTH).append(' ').append(HEIGHT).append("'>");

        svg.append("<rect width='100%' height='100%' fill='#f4f6f8'/>");

        // 随机贝塞尔干扰曲线（同为 <path>，与字符笔画混淆）
        for (int i = 0; i < 6; i++) {
            int x1 = SECURE_RANDOM.nextInt(WIDTH);
            int y1 = SECURE_RANDOM.nextInt(HEIGHT);
            int cx = SECURE_RANDOM.nextInt(WIDTH);
            int cy = SECURE_RANDOM.nextInt(HEIGHT);
            int x2 = SECURE_RANDOM.nextInt(WIDTH);
            int y2 = SECURE_RANDOM.nextInt(HEIGHT);
            svg.append("<path d='M ").append(x1).append(' ').append(y1)
                    .append(" Q ").append(cx).append(' ').append(cy)
                    .append(' ').append(x2).append(' ').append(y2)
                    .append("' fill='none' stroke='").append(randomColor())
                    .append("' stroke-width='1.3' opacity='0.45'/>");
        }

        // 干扰散点
        for (int i = 0; i < 12; i++) {
            svg.append("<circle cx='").append(SECURE_RANDOM.nextInt(WIDTH))
                    .append("' cy='").append(SECURE_RANDOM.nextInt(HEIGHT))
                    .append("' r='").append(1 + SECURE_RANDOM.nextInt(3))
                    .append("' fill='").append(randomColor())
                    .append("' opacity='0.35'/>");
        }

        int charCount = text.length();
        int startX = 12;
        int spacing = (WIDTH - 24) / Math.max(charCount, 1);

        for (int i = 0; i < charCount; i++) {
            char ch = Character.toLowerCase(text.charAt(i));
            double[][] strokes = GLYPH_STROKES.getOrDefault(ch, GLYPH_STROKES.get('?'));
            double tx = startX + i * spacing + (SECURE_RANDOM.nextDouble() * 3.0 - 1.5);
            double ty = 15 + (SECURE_RANDOM.nextDouble() * 10.0 - 5.0);
            int rotation = SECURE_RANDOM.nextInt(33) - 16;
            double scale = 0.90 + SECURE_RANDOM.nextDouble() * 0.25;
            String color = randomColor();
            String pathData = buildJitteredPathData(strokes);

            svg.append("<path d='").append(pathData).append("'")
                    .append(" fill='none' stroke='").append(color).append("'")
                    .append(" stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'")
                    .append(" transform='translate(").append(fmt(tx)).append(' ').append(fmt(ty)).append(')')
                    .append(" rotate(").append(rotation).append(" 8 12)")
                    .append(" scale(").append(fmt(scale)).append(")'/>");
        }

        svg.append("</svg>");
        return svg.toString();
    }

    private static String buildJitteredPathData(double[][] strokes) {
        StringBuilder d = new StringBuilder(128);
        for (double[] polyline : strokes) {
            if (polyline.length < 4) {
                continue;
            }
            for (int idx = 0; idx < polyline.length; idx += 2) {
                double jx = polyline[idx] + (SECURE_RANDOM.nextDouble() * 1.1 - 0.55);
                double jy = polyline[idx + 1] + (SECURE_RANDOM.nextDouble() * 1.1 - 0.55);
                if (idx == 0) {
                    d.append("M ").append(fmt(jx)).append(' ').append(fmt(jy)).append(' ');
                } else {
                    d.append("L ").append(fmt(jx)).append(' ').append(fmt(jy)).append(' ');
                }
            }
        }
        return d.toString().trim();
    }

    private static String fmt(double val) {
        return String.format(Locale.ROOT, "%.2f", val);
    }

    private static String randomColor() {
        return COLORS[SECURE_RANDOM.nextInt(COLORS.length)];
    }

    private static String toDataUri(String svg) {
        return "data:image/svg+xml;base64," + Base64.encode(svg.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<Character, double[][]> buildGlyphStrokes() {
        Map<Character, double[][]> m = new HashMap<>(48);
        // Digits 0-9
        m.put('0', new double[][]{{3, 2, 13, 2, 14, 12, 13, 22, 3, 22, 2, 12, 3, 2}, {4, 19, 12, 5}});
        m.put('1', new double[][]{{5, 6, 8, 2, 8, 22}, {4, 22, 12, 22}});
        m.put('2', new double[][]{{2, 6, 5, 2, 12, 2, 14, 6, 13, 11, 2, 22, 14, 22}});
        m.put('3', new double[][]{{2, 4, 6, 2, 12, 2, 14, 6, 11, 11, 6, 11}, {11, 11, 14, 16, 12, 22, 5, 22, 2, 19}});
        m.put('4', new double[][]{{11, 22, 11, 2, 2, 15, 15, 15}});
        m.put('5', new double[][]{{13, 2, 3, 2, 3, 11, 11, 11, 14, 15, 12, 22, 4, 22, 2, 19}});
        m.put('6', new double[][]{{13, 4, 9, 2, 4, 4, 2, 12, 3, 21, 12, 22, 14, 16, 12, 11, 3, 12}});
        m.put('7', new double[][]{{2, 2, 14, 2, 6, 22}});
        m.put('8', new double[][]{{4, 11, 2, 6, 5, 2, 11, 2, 14, 6, 12, 11, 4, 11, 2, 17, 5, 22, 11, 22, 14, 17, 12, 11}});
        m.put('9', new double[][]{{13, 12, 4, 12, 2, 7, 4, 2, 12, 2, 14, 10, 12, 20, 6, 22, 3, 20}});

        // Math operators
        m.put('+', new double[][]{{8, 5, 8, 19}, {2, 12, 14, 12}});
        m.put('-', new double[][]{{2, 12, 14, 12}});
        m.put('*', new double[][]{{8, 4, 8, 20}, {3, 7, 13, 17}, {13, 7, 3, 17}});
        m.put('/', new double[][]{{13, 3, 3, 21}});
        m.put('=', new double[][]{{2, 9, 14, 9}, {2, 15, 14, 15}});
        m.put('?', new double[][]{{3, 6, 6, 2, 11, 2, 14, 6, 12, 10, 8, 13, 8, 16}, {8, 20, 8, 22}});

        // Lowercase letters a-z
        m.put('a', new double[][]{{13, 9, 13, 22}, {13, 11, 9, 8, 4, 10, 2, 15, 4, 21, 9, 22, 13, 19}});
        m.put('b', new double[][]{{3, 2, 3, 22}, {3, 11, 8, 8, 13, 11, 14, 16, 12, 21, 7, 22, 3, 19}});
        m.put('c', new double[][]{{13, 10, 9, 8, 4, 10, 2, 15, 4, 21, 9, 22, 13, 20}});
        m.put('d', new double[][]{{13, 2, 13, 22}, {13, 11, 8, 8, 4, 11, 2, 16, 4, 21, 9, 22, 13, 19}});
        m.put('e', new double[][]{{2, 15, 14, 15, 13, 10, 8, 8, 4, 10, 2, 15, 4, 21, 9, 22, 13, 20}});
        m.put('f', new double[][]{{13, 3, 9, 2, 7, 5, 7, 22}, {3, 10, 12, 10}});
        m.put('g', new double[][]{{13, 10, 8, 8, 4, 10, 2, 15, 4, 20, 9, 20, 13, 17}, {13, 8, 13, 23, 9, 24, 4, 23}});
        m.put('h', new double[][]{{3, 2, 3, 22}, {3, 12, 8, 8, 13, 11, 13, 22}});
        m.put('i', new double[][]{{8, 9, 8, 22}, {8, 4, 8, 5}});
        m.put('j', new double[][]{{10, 9, 10, 22, 7, 24, 4, 22}, {10, 4, 10, 5}});
        m.put('k', new double[][]{{3, 2, 3, 22}, {13, 8, 4, 15, 14, 22}});
        m.put('l', new double[][]{{6, 2, 6, 20, 11, 22}});
        m.put('m', new double[][]{{2, 22, 2, 8}, {2, 11, 6, 8, 8, 11, 8, 22}, {8, 11, 12, 8, 14, 11, 14, 22}});
        m.put('n', new double[][]{{3, 22, 3, 8}, {3, 11, 8, 8, 13, 11, 13, 22}});
        m.put('o', new double[][]{{8, 8, 13, 10, 14, 15, 13, 20, 8, 22, 3, 20, 2, 15, 3, 10, 8, 8}});
        m.put('p', new double[][]{{3, 8, 3, 24}, {3, 11, 8, 8, 13, 10, 14, 15, 12, 20, 7, 21, 3, 18}});
        m.put('q', new double[][]{{13, 8, 13, 24}, {13, 11, 8, 8, 3, 10, 2, 15, 4, 20, 9, 21, 13, 18}});
        m.put('r', new double[][]{{4, 22, 4, 8}, {4, 12, 8, 8, 13, 9}});
        m.put('s', new double[][]{{13, 10, 8, 8, 4, 10, 4, 13, 12, 16, 12, 20, 7, 22, 3, 20}});
        m.put('t', new double[][]{{8, 3, 8, 20, 12, 22}, {4, 9, 12, 9}});
        m.put('u', new double[][]{{3, 8, 3, 19, 7, 22, 13, 19}, {13, 8, 13, 22}});
        m.put('v', new double[][]{{2, 8, 8, 22, 14, 8}});
        m.put('w', new double[][]{{2, 8, 5, 22, 8, 13, 11, 22, 14, 8}});
        m.put('x', new double[][]{{3, 8, 13, 22}, {13, 8, 3, 22}});
        m.put('y', new double[][]{{3, 8, 8, 18}, {13, 8, 5, 24}});
        m.put('z', new double[][]{{3, 8, 13, 8, 3, 22, 13, 22}});
        return m;
    }

    public static class CaptchaResult {
        private final String imageBase64;
        private final String answer;

        public CaptchaResult(String imageBase64, String answer) {
            this.imageBase64 = imageBase64;
            this.answer = answer;
        }

        public String getImageBase64() {
            return imageBase64;
        }

        public String getAnswer() {
            return answer;
        }
    }
}
