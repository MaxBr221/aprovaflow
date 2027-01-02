package com.aprovaflow.auth;

import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration
@EnableConfigurationProperties({AuthMailProperties.class, AuthActionProperties.class})
public class AuthMailConfig {

    @Bean
    @ConditionalOnProperty(prefix = "aprovaflow.mail", name = "enabled", havingValue = "true")
    public JavaMailSender aprovaflowJavaMailSender(AuthMailProperties properties) {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        mailSender.setHost(properties.smtpHost());
        mailSender.setPort(properties.smtpPort());
        if (!properties.smtpUsername().isBlank()) {
            mailSender.setUsername(properties.smtpUsername());
            mailSender.setPassword(properties.smtpPassword());
        }
        Properties javaMailProps = mailSender.getJavaMailProperties();
        javaMailProps.put("mail.smtp.auth", Boolean.toString(properties.smtpAuth()));
        javaMailProps.put("mail.smtp.starttls.enable", Boolean.toString(properties.smtpStarttls()));
        return mailSender;
    }

    @Bean
    @ConditionalOnProperty(prefix = "aprovaflow.mail", name = "enabled", havingValue = "true")
    public AuthEmailSender smtpAuthEmailSender(
            JavaMailSender mailSender, AuthMailProperties properties) {
        return new SmtpAuthEmailSender(mailSender, properties);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "aprovaflow.mail",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    public AuthEmailSender loggingAuthEmailSender() {
        return new LoggingAuthEmailSender();
    }
}
