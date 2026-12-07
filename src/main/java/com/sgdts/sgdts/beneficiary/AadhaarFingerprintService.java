package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/** Stores a keyed fingerprint for duplicate detection without persisting the Aadhaar number. */
@Service
public class AadhaarFingerprintService {
    private static final String ALGORITHM = "HmacSHA256";
    private final String key;

    public AadhaarFingerprintService(@Value("${sgdts.identity.aadhaar-hmac-key:}") String key) {
        this.key = key;
    }

    public String fingerprint(String aadhaarNumber) {
        if (aadhaarNumber == null || !aadhaarNumber.matches("^[0-9]{12}$")) {
            throw new BusinessException("Aadhaar number must contain exactly 12 digits");
        }
        if (key == null || key.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Configure SGDTS_AADHAAR_HMAC_KEY with at least 32 characters before registering beneficiaries");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(aadhaarNumber.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Aadhaar fingerprinting is unavailable", e);
        }
    }
}
