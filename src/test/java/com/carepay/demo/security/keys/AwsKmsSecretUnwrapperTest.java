package com.carepay.demo.security.keys;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.DecryptRequest;
import software.amazon.awssdk.services.kms.model.DecryptResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AwsKmsSecretUnwrapperTest {
    @Test
    void decryptsTheCiphertextBlobWithKms() {
        final KmsClient kms = mock(KmsClient.class);
        when(kms.decrypt(any(DecryptRequest.class))).thenReturn(DecryptResponse.builder().plaintext(SdkBytes.fromByteArray(new byte[]{1, 2, 3})).build());

        final byte[] plain = new AwsKmsSecretUnwrapper(kms).unwrap(new byte[]{9, 9});

        assertThat(plain).containsExactly(1, 2, 3);
        final var request = ArgumentCaptor.forClass(DecryptRequest.class);
        verify(kms).decrypt(request.capture());
        assertThat(request.getValue().ciphertextBlob().asByteArray()).containsExactly(9, 9);
    }
}
