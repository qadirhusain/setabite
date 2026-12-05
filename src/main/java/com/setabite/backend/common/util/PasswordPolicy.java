package com.setabite.backend.common.util;

import com.setabite.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/** Password rules: DTO annotations ke liye REGEX/MESSAGE, aur service-level extra checks */
public final class PasswordPolicy {

    private PasswordPolicy() {}

    /** Chhota letter + bada letter + number + special character, space nahi. Length alag se @Size se check hoti hai. */
    public static final String REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s])\\S+$";
    public static final String MESSAGE =
            "Password mein kam se kam ek chhota letter, ek bada letter, ek number aur ek special character hona chahiye (space nahi)";

    private static final Set<String> COMMON = Set.of(
            "password@123", "password@1234", "password@12", "password#123", "password1!", "password123!",
            "passw0rd!", "p@ssw0rd", "p@ssword1", "p@ssw0rd1", "qwerty@123", "qwerty@1234", "qwerty123!",
            "admin@123", "admin@1234", "admin#123", "welcome@123", "welcome@1234", "welcome1!",
            "india@123", "india@1234", "iloveyou@1", "iloveyou1!", "abcd@1234", "abcd@12345", "abc@12345",
            "pass@1234", "pass@12345", "test@1234", "test@12345", "setabite@123", "setabite@1234",
            "letmein@123", "monkey@123", "dragon@123", "master@123", "login@1234", "user@1234", "changeme@1");

    /**
     * BCrypt sirf pehle 72 bytes padhta hai, aur bahut common passwords (jo regex pass kar jaate hain) bhi roke jaate hain.
     * Email ka naam password mein ho to bhi mana.
     */
    public static void assertAcceptable(String password, String email) {
        if (password == null) throw bad("Password zaroori hai");
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw bad("Password bahut lamba hai (zyada se zyada 72 bytes)");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) {
            throw bad("Ye password bahut common hai, koi aur password chunein");
        }
        if (email != null && email.contains("@")) {
            String local = email.substring(0, email.indexOf('@')).toLowerCase(Locale.ROOT);
            if (local.length() >= 4 && lower.contains(local)) {
                throw bad("Password mein apna email ka naam mat rakhein");
            }
        }
    }

    private static ApiException bad(String msg) {
        return new ApiException(HttpStatus.BAD_REQUEST, msg);
    }
}
