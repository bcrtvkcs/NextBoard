package dev.nextboard;

import android.app.KeyguardManager;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.security.keystore.UserNotAuthenticatedException;
import android.util.Log;
import java.security.KeyStore;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** For the locked clips. Gboard has no permission to ask for a finger, so Android's own screen does it, the one with the fingerprint and the PIN. That one tells a keyboard nothing,
 *  but a key in Android's keystore can be made to work only right after it, and no app can pretend that. */
final class Lock {
    private static final String KEY = "nextboard.lock", STORE = "AndroidKeyStore";
    /** How long the key works after the finger, or after the phone was unlocked with it. */
    private static final int SECONDS = 30;
    private final InputMethodService ime;
    private long asked;

    Lock(InputMethodService ime) { this.ime = ime; }

    private KeyguardManager guard() { return ime.getSystemService(KeyguardManager.class); }
    /** Without a PIN, pattern or password on the phone there is nothing to ask for. */
    BooleanSupplier possible = () -> guard().isDeviceSecure();
    /** The phone is locked now: whoever holds it sees no clips, like Android's own clipboard then. Not true on a phone without a PIN. */
    BooleanSupplier closed = () -> guard().isDeviceLocked();
    /** Was it the user, just now? Not on the main thread. The test has answers of its own. */
    BooleanSupplier proved = this::isProved;
    private boolean isProved() {
        try {
            KeyStore s = KeyStore.getInstance(STORE);
            s.load(null);
            SecretKey k = (SecretKey) s.getKey(KEY, null);
            if (k == null) k = make();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            try { c.init(Cipher.ENCRYPT_MODE, k); }
            // the phone had no PIN for a while; it has one now, or this throws
            catch (KeyPermanentlyInvalidatedException e) { s.deleteEntry(KEY); c.init(Cipher.ENCRYPT_MODE, make()); }
            c.doFinal(new byte[16]); // some phones say no only here
            return true;
        } catch (UserNotAuthenticatedException e) { return false; }
        catch (Exception e) { Log.w(Start.TAG, "lock", e); return false; }
    }
    private static SecretKey make() throws Exception {
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true).setUserAuthenticationParameters(SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL).build());
        return g.generateKey();
    }

    /** Android's screen over the app. The keyboard goes away for it. */
    Runnable ask = this::openAsk;
    private void openAsk() {
        @SuppressWarnings("deprecation") // the newer way needs the permission Gboard does not have
        Intent i = guard().createConfirmDeviceCredentialIntent("NextBoard", Deck.say("Open your locked clips", "کلیپ‌های قفل‌شده را باز کنید"));
        if (i == null) return;
        asked = SystemClock.elapsedRealtime();
        ime.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
    }
    /** The keyboard is there again. True once: it went away for that screen, a moment ago. */
    boolean back() { boolean was = asked > 0 && SystemClock.elapsedRealtime() - asked < 60_000; asked = 0; return was; }
}
