package com.carepay.demo.security.keys;

import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Matches when AWS KMS should protect the secrets: forced with {@code encryption.provider=aws-kms}, disabled with
 * {@code encryption.provider=local}, and with the default ({@code auto}) when the application runs in an AWS runtime.
 * <p>
 * Detection only looks at variables that AWS injects into the runtime, never at {@code AWS_REGION} or credentials: a
 * developer machine with AWS variables exported in the shell must not switch to KMS by accident.
 * <ul>
 *     <li>EKS with IAM roles for service accounts: {@code AWS_WEB_IDENTITY_TOKEN_FILE}</li>
 *     <li>ECS and EKS Pod Identity: {@code AWS_CONTAINER_CREDENTIALS_RELATIVE_URI} / {@code _FULL_URI}</li>
 *     <li>Lambda, ECS, Elastic Beanstalk: {@code AWS_EXECUTION_ENV}, {@code AWS_LAMBDA_FUNCTION_NAME}</li>
 * </ul>
 * Plain EC2 instance profiles are not detected (that would need a network call): set {@code encryption.provider=aws-kms}.
 */
class OnAwsRuntimeCondition extends SpringBootCondition {
    private static final List<String> AWS_RUNTIME_VARIABLES = List.of(
            "AWS_WEB_IDENTITY_TOKEN_FILE",
            "AWS_CONTAINER_CREDENTIALS_RELATIVE_URI",
            "AWS_CONTAINER_CREDENTIALS_FULL_URI",
            "AWS_EXECUTION_ENV",
            "AWS_LAMBDA_FUNCTION_NAME");

    @Override
    public ConditionOutcome getMatchOutcome(final ConditionContext context, final AnnotatedTypeMetadata metadata) {
        final Environment environment = context.getEnvironment();
        final String provider = environment.getProperty("encryption.provider", "auto");
        if ("aws-kms".equals(provider)) {
            return ConditionOutcome.match("encryption.provider=aws-kms");
        }
        if (!"auto".equals(provider)) {
            return ConditionOutcome.noMatch("encryption.provider=" + provider);
        }
        return AWS_RUNTIME_VARIABLES.stream().filter(environment::containsProperty).findFirst()
                .map(variable -> ConditionOutcome.match("AWS runtime detected (" + variable + ")"))
                .orElseGet(() -> ConditionOutcome.noMatch("no AWS runtime detected"));
    }
}
