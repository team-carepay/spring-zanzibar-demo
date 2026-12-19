package com.carepay.demo.security.keys;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/** Fallback when no other {@link SecretUnwrapper} applies: secrets are configured unprotected (development only). */
@Slf4j
@AutoConfiguration(after = AwsKmsSecretUnwrapperAutoConfiguration.class)
public class PlainSecretUnwrapperAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(SecretUnwrapper.class)
    SecretUnwrapper plainSecretUnwrapper() {
        log.warn("No cloud KMS in use: encryption keys are read from configuration unprotected. Development only!");
        return new PlainSecretUnwrapper();
    }
}
