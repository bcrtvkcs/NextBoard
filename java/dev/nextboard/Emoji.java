package dev.nextboard;

import android.inputmethodservice.InputMethodService;
import android.os.Parcel;
import android.text.InputType;
import android.util.Log;
import android.view.inputmethod.EditorInfo;

/** Gboard has emoji only for text fields that are no password, and Termux says it is one that is readable. While its emoji are open,
 *  it hears that the field is a plain text field; for typing it hears what the app said, else words would go wrong in such an app. */
final class Emoji {
    private static final String NEVER = "disallowEmojiKeyboard";
    private final InputMethodService ime;
    /** What the app said, while Gboard hears something else. */
    private EditorInfo real;

    Emoji(InputMethodService i) { ime = i; }

    boolean on() { return real != null; }

    /** Does Gboard refuse emoji here, and may we change that? Not in a real password. */
    boolean refused() {
        EditorInfo e = ime.getCurrentInputEditorInfo();
        if (e == null || on()) return false;
        int type = e.inputType & InputType.TYPE_MASK_CLASS, kind = e.inputType & InputType.TYPE_MASK_VARIATION;
        if (type == InputType.TYPE_CLASS_TEXT) {
            if (kind == InputType.TYPE_TEXT_VARIATION_PASSWORD || kind == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) return false;
            return kind == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || e.privateImeOptions != null && e.privateImeOptions.contains(NEVER);
        }
        return !(type == InputType.TYPE_CLASS_NUMBER && kind == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    static EditorInfo copy(EditorInfo was) {
        Parcel p = Parcel.obtain();
        was.writeToParcel(p, 0);
        p.setDataPosition(0);
        EditorInfo e = EditorInfo.CREATOR.createFromParcel(p);
        p.recycle();
        return e;
    }

    void allow() {
        EditorInfo was = ime.getCurrentInputEditorInfo();
        EditorInfo e = copy(was);
        e.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if ((was.inputType & InputType.TYPE_MASK_CLASS) == 0) e.imeOptions |= EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (e.privateImeOptions != null) e.privateImeOptions = e.privateImeOptions.replace(NEVER, "");
        if (tell(e)) real = was;
    }
    void back() {
        EditorInfo e = real;
        real = null;
        if (e != null && told == ime.getCurrentInputEditorInfo()) tell(e); // else the user is in another field already
    }

    private EditorInfo told;
    private boolean tell(EditorInfo e) {
        try {
            Log.i(Start.TAG, "field told as type " + Integer.toHexString(e.inputType));
            told = e;
            Keys.start(ime, Keys.started(ime), e, true);
            return true;
        } catch (Throwable x) { Log.e(Start.TAG, "field", x); return false; }
    }
}
