package com.carepay.demo.security.keys;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The {@link SecretUnwrapper} comes from auto-configuration: AWS KMS on AWS, otherwise plain (development). */
@Configuration
@EnableConfigurationProperties(EncryptionProperties.class)
public class KeysConfiguration {

    @Bean
    @ConditionalOnMissingBean(MasterKeyProvider.class)
    MasterKeyProvider masterKeyProvider(final EncryptionProperties properties, final SecretUnwrapper unwrapper) {
        return new ConfiguredMasterKeyProvider(properties, unwrapper);
    }
}
