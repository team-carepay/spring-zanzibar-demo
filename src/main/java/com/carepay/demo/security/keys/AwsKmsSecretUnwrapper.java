package com.carepay.demo.security.keys;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.DecryptRequest;

/**
 * Secrets are AWS KMS ciphertext blobs; the (symmetric) KMS key id is embedded in the blob.
 */
@RequiredArgsConstructor
public class AwsKmsSecretUnwrapper implements SecretUnwrapper {
    private final KmsClient kms;

    @Override
    public byte[] unwrap(final byte[] protectedSecret) {
        return kms.decrypt(DecryptRequest.builder().ciphertextBlob(SdkBytes.fromByteArray(protectedSecret)).build())
                .plaintext().asByteArray();
    }
}
