package com.carepay.demo.security.keys;

/** Development only: secrets are configured unprotected. */
public class PlainSecretUnwrapper implements SecretUnwrapper {
    @Override
    public byte[] unwrap(final byte[] protectedSecret) {
        return protectedSecret;
    }
}
