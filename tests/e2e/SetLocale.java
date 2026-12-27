import android.os.LocaleList;

/** Changes Android's language, as its Settings do. Runs on the emulator, as root, through app_process:
 * device.set_language. LocalePicker isn't in the SDK, hence the reflection. */
public final class SetLocale {
    private SetLocale() {
    }

    public static void main(final String[] args) throws ReflectiveOperationException {
        Class.forName("com.android.internal.app.LocalePicker")
                .getMethod("updateLocales", LocaleList.class)
                .invoke(null, LocaleList.forLanguageTags(args[0]));
    }
}
