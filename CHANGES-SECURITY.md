# SETABITE: security fixes (is zip mein)

## Pehle ye karo
1. `mvnw clean compile`: sandbox mein Maven Central nahi tha, isliye full compile yahan nahi ho paya (sirf javac se internal check + regex tests). Koi error aaye to bhej do.
2. App start par Flyway **V8__security_hardening.sql** chalega (purane users `email_verified=TRUE` ho jaate hain, admin ka login nahi tootega).
3. Env/config (secrets tum handle karoge, application.yaml touch nahi kiya):
   - `APP_AUTH_DEV_RETURN_OTP=true` sirf local dev (signup response mein `devOtp` aata hai). Prod mein kabhi nahi.
   - `APP_MAIL_LOG_LINKS=true` sirf local dev (SMTP ke bina OTP/reset link log mein dikhta hai). Default false.
   - `app.auth.otp-minutes` (default 10).
   - Razorpay keys, JWT secret, DB/Redis password: jo application.yaml mein plain hain unhe rotate karke env mein daalo. **Git history mein purane secrets rehte hain, rotate zaroori hai.**

## Auth
- Signup ab `202` deta hai, token nahi. Email par 6-digit OTP -> `POST /api/auth/verify-email` -> token.
- `POST /api/auth/resend-otp` (60s cooldown). Login par unverified: `403 EMAIL_NOT_VERIFIED`.
- OTP: 5 galat attempt par invalid, HMAC-hash store, constant-time compare.
- Pre-hijack fix: unverified account naye signup/Google login se replace; verified email par signup = same generic 202 + asli maalik ko notice email (email enumeration band).
- Strong password: 8-72, chhota+bada+number+special, common-password blocklist, email-naam nahi. Reset par bhi.
- Login timing equalized, sirf galat password par email-wide limit (20/ghanta), OTP/mail bombing limits.
- Password reset par purane JWT invalid (`password_changed_at`), saare reset/OTP tokens invalid, confirmation email.
- Logout tokens DB (`revoked_tokens`) mein: restart/Redis ke bina bhi revoked. Roz 03:15 cleanup job.
- Welcome email (verify ke baad / Google signup), password-changed email.

## Business
- Admin approve sirf PENDING par, reject PENDING/VERIFIED par (409 baaki par). Decision email dono (shop + influencer).
- Review (PENDING) ke dauran shop docs/photos/city/address aur influencer city/links/followers lock.
- Influencer verified ke baad followers 25%+ badle ya city/link badle to dobara PENDING.
- URL rules: Instagram/YouTube sirf https + sahi domain, maps link http(s) only, followers/fee ki upper limit.
- City matching: whitespace/case normalize (DB mein bhi V8 se).
- Free plan har shop ko sirf ek baar. Manual payment confirm ab `{reference, amountPaise, note}` maangta hai aur amount order se match hona chahiye (BREAKING: `POST /api/admin/orders/{id}/confirm-payment` ab body leta hai).
- Hire request/accept/reject par email.
- File delete ab commit ke baad, rollback par naya upload clean.
- Paging har jagah max 50, DB constraint race par 500 ki jagah 409.
- `.gitignore`: private-uploads, .env, keys.

## Abhi NAHI kiya (honest list)
- Admin 2FA, influencer ke social account ka ownership proof.
- application.yaml items: Redis password/TLS, `show-sql`, secrets rotation.
- Real compile + integration tests (tumhari machine par chalane honge).
- Postman: purane tests ke strong passwords badle, signup/verify flow update hua; manual confirm-payment ka request agar tumne alag banaya ho to body add karna hoga.
