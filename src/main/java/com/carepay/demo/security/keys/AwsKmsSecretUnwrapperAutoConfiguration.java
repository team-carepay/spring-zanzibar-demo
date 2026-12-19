package com.carepay.demo.security.keys;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import software.amazon.awssdk.services.kms.KmsClient;

/**
 * Uses AWS KMS to unwrap secrets when running on AWS (see {@link OnAwsRuntimeCondition}). Backs off when the
 * application defines its own {@link SecretUnwrapper}, e.g. for another cloud.
 */
@AutoConfiguration
@ConditionalOnClass(KmsClient.class)
@Conditional(OnAwsRuntimeCondition.class)
public class AwsKmsSecretUnwrapperAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(SecretUnwrapper.class)
    SecretUnwrapper awsKmsSecretUnwrapper() {
        // region and credentials come from the standard AWS environment (AWS_REGION, IAM role, ...), not from our config
        return new AwsKmsSecretUnwrapper(KmsClient.create());
    }
}
