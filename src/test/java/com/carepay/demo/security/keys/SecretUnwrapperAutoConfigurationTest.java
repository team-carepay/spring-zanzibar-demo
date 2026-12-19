package com.carepay.demo.security.keys;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SecretUnwrapperAutoConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AwsKmsSecretUnwrapperAutoConfiguration.class, PlainSecretUnwrapperAutoConfiguration.class));

    @BeforeEach
    void region() {
        System.setProperty("aws.region", "eu-west-1"); // KmsClient.create() needs a region; no AWS call is made
    }

    @AfterEach
    void clearRegion() {
        System.clearProperty("aws.region");
    }

    @Test
    void defaultsToPlainOutsideAws() {
        runner.run(context -> assertThat(context.getBean(SecretUnwrapper.class)).isInstanceOf(PlainSecretUnwrapper.class));
    }

    @Test
    void awsRegionAloneDoesNotSwitchToKms() {
        runner.withPropertyValues("AWS_REGION=eu-west-1", "AWS_DEFAULT_REGION=eu-west-1", "AWS_ACCESS_KEY_ID=x")
                .run(context -> assertThat(context.getBean(SecretUnwrapper.class)).isInstanceOf(PlainSecretUnwrapper.class));
    }

    @Test
    void usesKmsOnEachAwsRuntime() {
        for (final String variable : new String[]{"AWS_WEB_IDENTITY_TOKEN_FILE", "AWS_CONTAINER_CREDENTIALS_RELATIVE_URI",
                "AWS_CONTAINER_CREDENTIALS_FULL_URI", "AWS_EXECUTION_ENV", "AWS_LAMBDA_FUNCTION_NAME"}) {
            runner.withPropertyValues(variable + "=x").run(context -> {
                assertThat(context).hasSingleBean(SecretUnwrapper.class);
                assertThat(context.getBean(SecretUnwrapper.class)).as(variable).isInstanceOf(AwsKmsSecretUnwrapper.class);
            });
        }
    }

    @Test
    void providerPropertyOverridesDetection() {
        runner.withPropertyValues("AWS_WEB_IDENTITY_TOKEN_FILE=x", "encryption.provider=local")
                .run(context -> assertThat(context.getBean(SecretUnwrapper.class)).isInstanceOf(PlainSecretUnwrapper.class));
        runner.withPropertyValues("encryption.provider=aws-kms")
                .run(context -> assertThat(context.getBean(SecretUnwrapper.class)).isInstanceOf(AwsKmsSecretUnwrapper.class));
    }

    @Test
    void userDefinedUnwrapperBacksOffBoth() {
        final SecretUnwrapper custom = secret -> secret;

        runner.withPropertyValues("AWS_WEB_IDENTITY_TOKEN_FILE=x")
                .withBean(SecretUnwrapper.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasSingleBean(SecretUnwrapper.class);
                    assertThat(context.getBean(SecretUnwrapper.class)).isSameAs(custom);
                });
    }
}
