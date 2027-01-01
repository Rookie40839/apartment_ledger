package com.apartmentledger.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
public class RedisConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    /**
     * Pings the shared connection before use and opens a new one if it does not answer. When a Redis
     * machine dies without closing its connections, Lettuce otherwise keeps waiting on the dead one
     * long after the standby has taken over, and every sign-in waits for the timeout. Costs one
     * extra round trip inside the data centre per use.
     */
    @Bean
    static BeanPostProcessor validateRedisConnections() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof LettuceConnectionFactory factory) {
                    factory.setValidateConnection(true);
                }
                return bean;
            }
        };
    }
}
