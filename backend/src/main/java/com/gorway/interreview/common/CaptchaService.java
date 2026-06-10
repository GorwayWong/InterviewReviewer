package com.gorway.interreview.common;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 图形验证码服务。
 *
 * <p>生成 4 位数字验证码图片，将答案存入 Redis（通过 token 关联），
 * 验证后立即删除，保证一次性使用。适用于发送邮箱验证码前的人机校验。</p>
 */
@Service
public class CaptchaService {

    private static final int WIDTH = 130;
    private static final int HEIGHT = 50;
    private static final int CODE_LENGTH = 4;
    private static final String REDIS_PREFIX = "captcha:";
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom random = new SecureRandom();

    public CaptchaService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 生成验证码。
     *
     * @return CaptchaBundle 包含 token、答案明文和 base64 PNG 图片
     */
    public CaptchaBundle generate() {
        String token = UUID.randomUUID().toString();
        String answer = randomCode(CODE_LENGTH);
        String imageBase64 = drawImage(answer);

        redisTemplate.opsForValue().set(REDIS_PREFIX + token, answer, DEFAULT_TTL);

        return new CaptchaBundle(token, imageBase64);
    }

    /**
     * 校验验证码。校验通过后立即删除 Redis 中的答案，保证一次性。
     *
     * @return true 表示验证通过
     */
    public boolean verify(String token, String answer) {
        if (token == null || token.isBlank() || answer == null || answer.isBlank()) {
            return false;
        }
        String key = REDIS_PREFIX + token;
        String expected = redisTemplate.opsForValue().get(key);
        if (expected == null) {
            return false;
        }
        if (expected.equals(answer.trim())) {
            redisTemplate.delete(key);
            return true;
        }
        return false;
    }

    /**
     * 绘图：白底 + 4 位数字（带轻微旋转和位移）+ 干扰线 + 噪点。
     */
    private String drawImage(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();

        try {
            // 抗锯齿
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // 白色背景
            g.setColor(new Color(0xF5, 0xF5, 0xF5));
            g.fillRect(0, 0, WIDTH, HEIGHT);

            // 噪点
            drawNoise(g, 80);

            // 干扰线
            drawInterferenceLines(g, 3);

            // 绘制数字，每个数字独立变换
            int charWidth = WIDTH / (code.length() + 1);
            int startX = charWidth / 2;
            for (int i = 0; i < code.length(); i++) {
                String ch = String.valueOf(code.charAt(i));
                drawChar(g, ch, startX + i * charWidth + randomOffset(6));
            }

            // 边框
            g.setColor(new Color(0xCC, 0xCC, 0xCC));
            g.setStroke(new BasicStroke(1));
            g.drawRect(0, 0, WIDTH - 1, HEIGHT - 1);
        } finally {
            g.dispose();
        }

        return toBase64(image);
    }

    /**
     * 绘制单个字符，带随机旋转、大小和垂直偏移。
     */
    private void drawChar(Graphics2D g, String ch, int x) {
        int fontSize = 28 + random.nextInt(8);                       // 28-35
        int y = HEIGHT / 2 + random.nextInt(10) - 5;                // 垂直方向轻微浮动
        double angle = Math.toRadians(random.nextInt(30) - 15);      // -15° ~ +15°

        Font font = new Font("Arial", Font.BOLD, fontSize);
        AffineTransform originalTransform = g.getTransform();

        g.translate(x, y);
        g.rotate(angle);
        g.setColor(randomDarkColor());
        g.setFont(font);
        g.drawString(ch, -g.getFontMetrics().stringWidth(ch) / 2, g.getFontMetrics().getAscent() / 2 - 2);

        g.setTransform(originalTransform);
    }

    /**
     * 绘制随机噪点。
     */
    private void drawNoise(Graphics2D g, int count) {
        for (int i = 0; i < count; i++) {
            int x = random.nextInt(WIDTH);
            int y = random.nextInt(HEIGHT);
            g.setColor(randomGray());
            g.fillOval(x, y, 2, 2);
        }
    }

    /**
     * 绘制干扰线。
     */
    private void drawInterferenceLines(Graphics2D g, int count) {
        for (int i = 0; i < count; i++) {
            int x1 = random.nextInt(WIDTH / 3);
            int y1 = random.nextInt(HEIGHT);
            int x2 = WIDTH - random.nextInt(WIDTH / 3);
            int y2 = random.nextInt(HEIGHT);
            g.setColor(randomGray());
            g.setStroke(new BasicStroke(1.2f + random.nextFloat()));
            g.drawLine(x1, y1, x2, y2);
        }
    }

    private BufferedImage toBufferedImage(java.awt.Image img) {
        if (img instanceof BufferedImage bi) {
            return bi;
        }
        BufferedImage bi = new BufferedImage(img.getWidth(null), img.getHeight(null), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bi.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return bi;
    }

    private String toBase64(BufferedImage image) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            throw new RuntimeException("Failed to encode captcha image", e);
        }
    }

    private String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(random.nextInt(10));
        }
        return sb.toString();
    }

    private int randomOffset(int range) {
        return random.nextInt(range * 2 + 1) - range;
    }

    private Color randomDarkColor() {
        return new Color(
            20 + random.nextInt(80),
            20 + random.nextInt(80),
            20 + random.nextInt(80)
        );
    }

    private Color randomGray() {
        int v = 150 + random.nextInt(80);
        return new Color(v, v, v);
    }

    /**
     * 验证码生成结果。
     */
    public record CaptchaBundle(String token, String imageBase64) {
    }
}
