package com.campusbook.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

/**
 * The logged-in account, as kept in the session. Spring Security erases the password hash after the
 * login, so a fingerprint of this hash stays here: it tells whether the password was changed since,
 * without keeping the hash itself in the session.
 */
public class AccountDetails extends User {

    private static final long serialVersionUID = 1L;

    private final String passwordFingerprint;

    public AccountDetails(com.campusbook.user.User account) {
        super(account.getEmail(), account.getPasswordHash(),
                AuthorityUtils.createAuthorityList("ROLE_" + account.getRole().name()));
        this.passwordFingerprint = fingerprint(account.getPasswordHash());
    }

    /** BCrypt adds a random salt, so even choosing the same password again gives another hash. */
    boolean hasSamePasswordAs(AccountDetails other) {
        return passwordFingerprint.equals(other.passwordFingerprint);
    }

    private static String fingerprint(String passwordHash) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(passwordHash.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java platform has SHA-256", ex);
        }
    }
}
