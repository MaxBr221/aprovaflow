package com.aprovaflow.support;

import com.aprovaflow.auth.AuthMailProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration
@EnableConfigurationProperties(SupportProperties.class)
public class SupportMailConfig {

    @Bean
    @ConditionalOnProperty(prefix = "aprovaflow.mail", name = "enabled", havingValue = "true")
    public SupportNotificationSender smtpSupportNotificationSender(
            JavaMailSender mailSender,
            AuthMailProperties mailProperties,
            SupportProperties supportProperties) {
        return new SmtpSupportNotificationSender(mailSender, mailProperties, supportProperties);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "aprovaflow.mail",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    public SupportNotificationSender loggingSupportNotificationSender() {
        return new LoggingSupportNotificationSender();
    }
}
