package com.apartmentledger.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/** A Redis failover must not leave the app waiting on the dead server's connection. */
class RedisConfigTest {

    @Test
    void checksTheSharedConnectionBeforeUse() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedisAutoConfiguration.class))
                .withUserConfiguration(RedisConfig.class)
                .run(context -> assertThat(context.getBean(LettuceConnectionFactory.class).getValidateConnection())
                        .isTrue());
    }
}
