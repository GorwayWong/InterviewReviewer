package com.gorway.interreview.auth;

import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.config.AppProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * 邮箱验证码发送器。
 *
 * <p>需要通过 spring.mail.* 配置 SMTP。没有邮件配置时拒绝发送，避免接口提示成功但用户收不到验证码。</p>
 */
@Service
public class EmailVerificationCodeSender {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties appProperties;

    public EmailVerificationCodeSender(ObjectProvider<JavaMailSender> mailSenderProvider, AppProperties appProperties) {
        this.mailSenderProvider = mailSenderProvider;
        this.appProperties = appProperties;
    }

    public void send(String email, String code, long ttlMinutes) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        String from = appProperties.getAuth().getVerificationMailFrom();
        if (mailSender == null || from == null || from.isBlank()) {
            throw new ApiException(503, "Email delivery is not configured");
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject(appProperties.getAuth().getVerificationMailSubject());
        message.setText("""
            您的 InterReview 注册验证码是：%s

            验证码 %d 分钟内有效。若非本人操作，请忽略此邮件。
            """.formatted(code, ttlMinutes));

        try {
            mailSender.send(message);
        } catch (MailException exception) {
            throw new ApiException(503, "Failed to send verification email");
        }
    }
}
