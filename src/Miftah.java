package com.noor.keyboard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.inputmethodservice.InputMethodService;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class Miftah {

    /** Clipboard history, stored only on the phone. Pinned items stay first. */
    static final class Clips {
        static final class Item {
            final String text;
            boolean pinned;
            Item(String text, boolean pinned) { this.text = text; this.pinned = pinned; }
        }

        private static final int MAX = 30; // unpinned items kept

        static List<Item> load(Context c) {
            List<Item> list = new ArrayList<>();
            try {
                String plain = Vault.open(Prefs.get(c).getString("clips", ""));
                JSONArray a = new JSONArray(plain == null ? "[]" : plain);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    list.add(new Item(o.getString("t"), o.optBoolean("p")));
                }
            } catch (JSONException ignored) {
            }
            return list;
        }

        private static void save(Context c, List<Item> list) {
            JSONArray a = new JSONArray();
            int loose = 0;
            for (boolean pinned : new boolean[]{true, false}) {
                for (Item item : list) {
                    if (item.pinned != pinned || (!pinned && ++loose > MAX)) continue;
                    try {
                        a.put(new JSONObject().put("t", item.text).put("p", pinned));
                    } catch (JSONException ignored) {
                    }
                }
            }
            String sealed = Vault.seal(a.toString());
            if (sealed != null) Prefs.get(c).edit().putString("clips", sealed).apply();
        }

        private static String digest(String text) {
            try {
                byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8"));
                return android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            }
        }

        static void add(Context c, String text) {
            SharedPreferences p = Prefs.get(c);
            // the same clipboard content is offered again each time the keyboard opens
            String mark = digest(text);
            if (mark.equals(p.getString("lastClip", ""))) return;
            List<Item> list = load(c);
            boolean pinned = false;
            for (int i = list.size() - 1; i >= 0; i--) {
                if (list.get(i).text.equals(text)) pinned |= list.remove(i).pinned;
            }
            list.add(0, new Item(text, pinned));
            p.edit().putString("lastClip", mark).apply();
            save(c, list);
        }

        static void togglePin(Context c, int index) {
            List<Item> list = load(c);
            if (index >= list.size()) return;
            list.get(index).pinned = !list.get(index).pinned;
            save(c, list);
        }

        static void remove(Context c, int index) {
            List<Item> list = load(c);
            if (index >= list.size()) return;
            list.remove(index);
            save(c, list);
        }

        static void clear(Context c) {
            Prefs.get(c).edit().remove("clips").apply();
        }
    }

    /** Text decoration applied while typing, plus frames around text. */
    static final class Decor {
        static final String[] NAMES = {"عادي", "تطـويل", "تَشكِيلُ", "خط سفلي", "مشطوب",
                "Bold", "Sans", "Script", "Fraktur", "Mono", "Circle", "Wide", "Square",
                "Italic", "Sans Italic", "Black ●", "Black ■", "Small", "Flip",
                "قلوب", "نجوم", "تاج", "موج", "نقاط", "خط علوي", "خطين", "مد", "دوائر", "أقواس", "همزات", "ورد", "مربعات",
                "Currency", "Asian", "Greek", "Curvy", "Magic", "Rune", "Soft", "Sup", "Paren", "Accent", "فارسي", "كاف", "ياء", "منقط", "دوائر٢", "ملكي", "أنيق", "فخم", "ناعم", "زهري", "لؤلؤ", "ملوكي", "رقيق", "مزين", "سحابة", "نجمة", "قلب", "ريشة", "تاج٢"};
        // combining marks added after each letter, for the styles from index 19 on
        private static final String[] MARKS = {"\u0651\u064E", "\u06ED\u0670", "\u065B", "\u06E4", "\u06EC",
                "\u0305", "\u0333", "\u0653", "\u06DF", "\u0654", "\u0655", "\u06E2", "\u20DE"};
        static final String[][] FRAMES = {
            {"✦ ", " ✦"},
            {"❖ ", " ❖"},
            {"◆◇ ", " ◇◆"},
            {"▓▒░ ", " ░▒▓"},
            {"♛ ", " ♛"},
            {"⚜️ ", " ⚜️"},
            {"🦋 ", " 🦋"},
            {"🌸🌿 ", " 🌿🌸"},
            {"💫 ", " 💫"},
            {"⭐️ ", " ⭐️"},
            {"❤️‍🔥 ", " ❤️‍🔥"},
            {"🤍 ", " 🤍"},
            {"⸙ ", " ⸙"},
            {"⌯ ", " ⌯"},
            {"╰☆☆ ", " ☆☆╮"},
            {"◦•●◉✿ ", " ✿◉●•◦"},
            {"¸.•'´ ", " `'•.¸"},
            {"✧･ﾟ ", " ﾟ･✧"},
            {"ღ ", " ღ"},
            {"۞ ", " ۞"},
            {"«-(¯`v´¯)-« ", " »-(¯`v´¯)-»"},
            {"—͟͞͞★ ", " ★͟͞͞—"},
            {"▂▃▅▇ ", " ▇▅▃▂"},
            {"☾ ", " ☽"},
            {"❥ ", " ❥"},
            {"𓆩 ", " 𓆪"},
            {"𓂀 ", " 𓂀"},
            {"〖 ", " 〗"},
            {"⦅ ", " ⦆"},
            {"ﮩ٨ـ ", " ـ٨ﮩ"},
            {"꧁", "꧂"}, {"꧁༺ ", " ༻꧂"}, {"『", "』"}, {"【", "】"}, {"《", "》"}, {"★彡 ", " 彡★"},
            {"•°¯`• ", " •´¯°•"}, {"﴾ ", " ﴿"}, {"✿ ", " ✿"}, {"❀ ", " ❀"}, {"♡ ", " ♡"}, {"💖 ", " 💖"},
            {"🌹 ", " 🌹"}, {"✨ ", " ✨"}, {"🔥 ", " 🔥"}, {"👑 ", " 👑"}, {"⟦", "⟧"}, {"⫷ ", " ⫸"},
            {"▁ ▂ ▄ ", " ▄ ▂ ▁"}, {"◥◣ ", " ◢◤"}, {"➳ ", " ➳"}, {"༄ ", " ࿐"}, {"『🖤 ", " 🖤』"},
            {"≪ ", " ≫"}, {"⊱✿ ", " ✿⊰"}, {"🕊️ ", " 🕊️"}, {"🌙 ", " 🌙"}, {"☆ﾟ.*･ ", " ･*.ﾟ☆"},
        };
        private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
        private static final String FLIP = "ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz";

        // styles after the first 32: look-alike alphabets, Arabic letter swaps, mixed marks
        private static final String[] ALPHABETS = {"₳฿₵ĐɆ₣₲ⱧłJ₭Ⱡ₥₦Ø₱QⱤ₴₮ɄV₩ӾɎⱫ", "卂乃匚ᗪ乇千Ꮆ卄丨ﾌҜㄥ爪几ㄖ卩Ɋ尺丂ㄒㄩᐯ山乂ㄚ乙", "αвc∂єƒgнιנкℓмησρqяѕтυνωχуz", "ค๒ƈɗﻉिﻭɦٱﻝᛕɭ๓กѻρ۹ɼรՇપ۷ฝซץչ", "ǟɮƈɖɛʄɢɦɨʝӄʟʍռօքզʀֆȶʊʋաӼʏʐ", "ᏗᏰፈᎴᏋᎦᎶᏂᎥᏠᏦᏝᎷᏁᎧᎮᎤᏒᏕᏖᏬᏉᏇጀᎩፚ", "ᗩᗷᑕᗪEᖴGᕼIᒍKᒪᗰᑎOᑭᑫᖇSTᑌᐯᗯ᙭Yᘔ", "ᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖqʳˢᵗᵘᵛʷˣʸᶻ", "⒜⒝⒞⒟⒠⒡⒢⒣⒤⒥⒦⒧⒨⒩⒪⒫⒬⒭⒮⒯⒰⒱⒲⒳⒴⒵", "áƀćđéƒǵħíĵķĺḿńőṕɋŕśŧúṽẃẍýź"};
        private static final String[] SWAPS = {"ك:ک ي:ی ه:ھ", "ك:ڪ ي:ي ه:ہ", "ي:ے ك:گ", "ر:ڒ د:ڎ س:ڛ ص:ڞ ط:ڟ ع:ۼ ل:ڷ ن:ڽ و:ۋ", "ر:ړ د:ډ ت:ټ ن:ڼ ي:ۍ ه:ە", "ا:آ ب:پ ج:چ ك:گ ف:ڤ ز:ژ", "ق:ڨ ف:ڢ ن:ں ه:ھ ك:ڪ"};
        private static final String[] MIXES = {"\u0651\u0650", "\u0652\u065C", "\u06DB", "\u06DA", "\u0653\u065F", "\u064B", "\u0656\u0657", "\u06D8", "\u06DE", "\u065E", "\u08F0", "\u0615"};
        private static final int BASE = 32;

        static boolean arabicStyle(int mode) {
            return mode < 5 || (mode >= 19 && mode < BASE) || mode >= BASE + ALPHABETS.length;
        }

        /** A short preview of the style, built the same way as typing. */
        static String sample(int mode) {
            String word = arabicStyle(mode) ? "محبكي" : "Abc";
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < word.length(); i++) out.append(apply(mode, word.substring(i, i + 1), out));
            return out.toString();
        }

        private static String extra(int i, char c, String ch) {
            if (i < ALPHABETS.length) {
                char low = Character.toLowerCase(c);
                if (low < 'a' || low > 'z') return ch;
                int[] points = ALPHABETS[i].codePoints().toArray();
                return low - 'a' < points.length ? new String(Character.toChars(points[low - 'a'])) : ch;
            }
            i -= ALPHABETS.length;
            if (i < SWAPS.length) {
                for (String pair : SWAPS[i].split(" ")) {
                    if (pair.charAt(0) == c) return pair.substring(2);
                }
                return ch;
            }
            i -= SWAPS.length;
            boolean arabic = c >= 0x0621 && c <= 0x064A;
            return arabic && i < MIXES.length ? ch + MIXES[i] : ch;
        }

        // letters that join to the following letter
        private static final String JOINING = "بتثجحخسشصضطظعغفقكلمنهيئ";
        private static int turn;

        static String apply(int mode, String ch, CharSequence before) {
            if (ch.length() != 1) return ch;
            char c = ch.charAt(0);
            boolean arabic = c >= 0x0621 && c <= 0x064A;
            char lower = Character.toLowerCase(c);
            boolean latin = lower >= 'a' && lower <= 'z';
            if (mode >= BASE) return extra(mode - BASE, c, ch);
            if (mode >= 19) {
                return c == ' ' || mode - 19 >= MARKS.length ? ch : ch + MARKS[mode - 19];
            }
            switch (mode) {
                case 1: {
                    if (!arabic || c == 'ء' || before == null || before.length() == 0) return ch;
                    char prev = before.charAt(before.length() - 1);
                    boolean lamAlef = prev == 'ل' && "اأإآ".indexOf(c) >= 0;
                    return JOINING.indexOf(prev) >= 0 && !lamAlef ? "ـ" + ch : ch;
                }
                case 2:
                    if (!arabic || "اىةءو".indexOf(c) >= 0) return ch;
                    return ch + "\u064E\u0650\u064F".charAt(turn++ % 3);
                case 3: return c == ' ' ? ch : ch + "\u0332";
                case 4: return c == ' ' ? ch : ch + "\u0336";
                case 5: return math(c, 0x1D400, 0x1D41A, 0x1D7CE);
                case 6: return math(c, 0x1D5D4, 0x1D5EE, 0x1D7EC);
                case 7: return math(c, 0x1D4D0, 0x1D4EA, 0);
                case 8: return math(c, 0x1D56C, 0x1D586, 0);
                case 9: return math(c, 0x1D670, 0x1D68A, 0x1D7F6);
                case 10: return math(c, 0x24B6, 0x24D0, 0);
                case 11: return math(c, 0xFF21, 0xFF41, 0xFF10);
                case 12: return math(c, 0x1F130, 0x1F130, 0);
                case 13: return c == 'h' ? "\u210E" : math(c, 0x1D434, 0x1D44E, 0);
                case 14: return math(c, 0x1D63C, 0x1D656, 0);
                case 15: return math(c, 0x1F150, 0x1F150, 0);
                case 16: return math(c, 0x1F170, 0x1F170, 0);
                case 17: return latin ? String.valueOf(SMALL.charAt(lower - 'a')) : ch;
                case 18: return latin ? String.valueOf(FLIP.charAt(lower - 'a')) : ch;
                default: return ch;
            }
        }

        private static String math(char c, int upper, int lower, int digit) {
            int point = c;
            if (c >= 'A' && c <= 'Z') point = upper + c - 'A';
            else if (c >= 'a' && c <= 'z') point = lower + c - 'a';
            else if (c >= '0' && c <= '9' && digit != 0) point = digit + c - '0';
            return new String(Character.toChars(point));
        }
    }

    static final class Emojis {
        static final String[] TABS = {"😀", "👋", "❤️", "🐱", "🍔", "⚽"};
        private static final String[] SETS = {
            "😀 😁 😂 😃 😄 😅 😆 😇 😈 😉 😊 😋 😌 😍 😎 😏 😐 😑 😒 😓 😔 😕 😖 😗 😘 😙 😚 😛 😜 😝 😞 😟 😠 😡 😢 😣 😤 😥 😦 😧 😨 😩 😪 😫 😬 😭 😮 😯 😰 😱 😲 😳 😴 😵 😶 😷 🙁 🙂 🙃 🙄 🤐 🤑 🤒 🤓 🤔 🤕 🤖 🤗 🤠 🤡 🤢 🤣 🤤 🤥 🤧 🤨 🤩 🤪 🤫 🤬 🤭 🤮 🤯 🥰 🥱 🥲 🥳 🥴 🥵 🥶 🥲 🥳 🥺 🫠 🫡 🫢 🫣 🫥 🫨 💀 👻 👽 🤖 💩",
            "👆 👇 👈 👉 👊 👋 👌 👍 👎 👏 👐 🤘 🤙 🤚 🤛 🤜 🤝 🤞 🤟 👋 ✋ ✌️ ✊ 💪 🙏 ✍️ 💅 🤳 🤲 🫶 🫰 🫵 🫱 🫲 👂 👃 👀 👅 👄 🧠 🫀 🦷 👦 👧 👨 👩 👪 👫 👬 👭 👮 👯 👰 👱 👲 👳 👴 👵 👶 👷 👸 🤵 👰 🤰 🤱 🙇 💁 🙅 🙆 🙋 🤦 🤷 🚶 🏃 💃 🕺",
            "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 🩷 🩵 🩶 💔 ❣️ 💓 💔 💕 💖 💗 💘 💙 💚 💛 💜 💝 💞 💟 💋 💌 💍 💎 🌹 🥀 🌷 🌸 💐 🌺 🌻 🌼 ✨ ⭐ 🌟 💫 🔥 💥 🎉 🎊 🎈 🎁 🎀 🏆 🥇 👑 💯 ✅ ❌ ❓ ❗",
            "🐀 🐁 🐂 🐃 🐄 🐅 🐆 🐇 🐈 🐉 🐊 🐋 🐌 🐍 🐎 🐏 🐐 🐑 🐒 🐓 🐔 🐕 🐖 🐗 🐘 🐙 🐚 🐛 🐜 🐝 🐞 🐟 🐠 🐡 🐢 🐣 🐤 🐥 🐦 🐧 🐨 🐩 🐪 🐫 🐬 🐭 🐮 🐯 🐰 🐱 🐲 🐳 🐴 🐵 🐶 🐷 🐸 🐹 🐺 🐻 🐼 🦀 🦁 🦂 🦃 🦄 🦅 🦆 🦇 🦈 🦉 🦊 🦋 🦌 🦍 🦎 🦏 🦐 🦑 🦒 🦓 🦔 🦕 🦖 🦗 🦘 🦙 🦚 🦛 🦜 🦝 🦞 🦟 🦠 🦡 🦢 🌰 🌱 🌲 🌳 🌴 🌵 🌙 ☀️ ⛅ 🌧️ ⛈️ ❄️ ☃️ 🌈 🌊 🌍",
            "🍅 🍆 🍇 🍈 🍉 🍊 🍋 🍌 🍍 🍎 🍏 🍐 🍑 🍒 🍓 🍔 🍕 🍖 🍗 🍘 🍙 🍚 🍛 🍜 🍝 🍞 🍟 🍠 🍡 🍢 🍣 🍤 🍥 🍦 🍧 🍨 🍩 🍪 🍫 🍬 🍭 🍮 🍯 🍰 🍱 🍲 🍳 🍴 🍵 🍶 🍷 🍸 🍹 🍺 🍻 🍼 🥐 🥑 🥒 🥓 🥔 🥕 🥖 🥗 🥘 🥙 🥚 🥛 🥜 🥝 🥞 🥟 🥠 🥡 🥢 🥣 🥤 🥥 🥦 🥧 🥨 🥩 🥪 🥫 🍓 🍒 🍑 🥭 🍍 🥝 🍉 🍇 🍌 🍋 🍊 🍎 🍏 🍐 ☕ 🧃 🧋 🧉",
            "⚽ 🏀 🏈 ⚾ 🎾 🏐 🎱 🏓 🏸 🥊 🥋 ⛳ 🎣 🎮 🎲 ♟️ 🎯 🎳 🎨 🎬 🎤 🎧 🎸 🎹 🥁 🎺 🚀 🚁 🚂 🚃 🚄 🚅 🚆 🚇 🚈 🚉 🚊 🚋 🚌 🚍 🚎 🚏 🚐 🚑 🚒 🚓 🚔 🚕 🚖 🚗 🚘 🚙 🚚 🚛 🚜 🚝 🚞 🚟 🚠 🚡 🚢 ✈️ 🚁 🏠 🏡 🏢 🏥 🏫 🕌 🕋 ⛪ 🏰 🗼 📱 💻 ⌚ 📷 💡 📚 ✏️ 📌 🔑 🔒 💰 💳 🛒 ⏰ ⏳",
        };

        static String[] list(int tab) {
            return SETS[tab].split(" ");
        }
    }

    public static class KeyboardView extends View {
        interface Listener {
            void onText(String s);
            void onType(String s);
            void onFrame(int index);
            void onVoice(boolean arabic);
            void onTranslate();
            void onLive();
            void onCloseBar();
            void onSpeak();
            void onMacroText(String s);
            void onMacro(String s);
            void onCommand(String cmd);
            void onSticker(String id);
        }

        private static final class Key {
            final String label, code;   // code: "t:" text, "m:" macro, "c:" command
            final float weight;
            final boolean special;
            final RectF r = new RectF();
            Key(String label, String code, float weight, boolean special) {
                this.label = label; this.code = code; this.weight = weight; this.special = special;
            }
        }

        private final Listener listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp;
        private final Path path = new Path();
        private Bitmap photo;
        private Typeface font;
        private final List<List<Key>> rows = new ArrayList<>();
        private SharedPreferences p;
        private boolean arabic = true, shift;
        private int page; // 0 letters, 1 symbols, 2 more symbols, 3 emoji, 4 stickers
        private int tab, stickerPage;
        private boolean listening;
        private String bar; // live translation strip, null when hidden

        void setBar(String text) {
            if (text == null ? bar == null : text.equals(bar)) return;
            bar = text;
            cancelPress();
            build();
        }
        private int langPage, clipPage, emojiTab, emojiPage, decorPage;
        private Sounds sounds;
        private boolean pickSource; // which side the language grid changes

        void setListening(boolean on) {
            if (listening == on) return;
            listening = on;
            cancelPress();
            build();
        }
        private final HashMap<String, Bitmap> thumbs = new HashMap<>();

        private Key pressed;
        private int pointer = -1;
        private float downX;
        private boolean consumed;
        private String[] alts;
        private int altIndex;
        private final RectF altBox = new RectF();

        private final Runnable longPress = this::onLong;
        // holding delete clears the whole field once; the undo key brings it back
        private final Runnable repeat = this::clearHeld;

        private void clearHeld() {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            listener.onCommand("clear");
        }

        KeyboardView(Context c, Listener l) {
            super(c);
            listener = l;
            sounds = new Sounds(c);
            dp = c.getResources().getDisplayMetrics().density;
            reload();
        }

        void releaseSounds() {
            sounds.release();
        }

        void reload() {
            p = Prefs.get(getContext());
            page = 0;
            shift = false;
            cancelPress();
            thumbs.clear();
            font = loadFont();
            File bg = new File(getContext().getFilesDir(), "background.jpg");
            photo = bg.exists() ? BitmapFactory.decodeFile(bg.getPath()) : null;
            build();
        }

        private Typeface loadFont() {
            int i = p.getInt("font", 0);
            int style = p.getInt("style", Typeface.NORMAL);
            if (i >= 0 && i < Prefs.FAMILIES.length) return Typeface.create(Prefs.FAMILIES[i], style);
            try {
                return Typeface.create(Typeface.createFromFile(new File(getContext().getFilesDir(), "font.ttf")), style);
            } catch (RuntimeException e) {
                return Typeface.create(Typeface.DEFAULT, style);
            }
        }

        private static Key text(String s) { return new Key(s, "t:" + s, 1, false); }
        private static Key cmd(String label, String c, float w) { return new Key(label, "c:" + c, w, true); }

        private List<Key> row(String chars) {
            List<Key> r = new ArrayList<>();
            for (String s : chars.split(" ")) r.add(text(shift && !arabic && page == 0 ? s.toUpperCase() : s));
            rows.add(r);
            return r;
        }

        private void build() {
            rows.clear();
            if (bar != null) {
                List<Key> strip = new ArrayList<>();
                strip.add(cmd("✕", "closeBar", 1));
                strip.add(new Key(bar, "b:", 7, true));
                strip.add(cmd("🔊", "speak", 1));
                rows.add(strip);
            }
            if (page >= 3) {
                // no toolbar
            } else if (p.getBoolean("tools", true)) {
                List<Key> tools = new ArrayList<>();
                tools.add(cmd("▲", "hideTools", 1));
                tools.add(cmd("⚙", "settings", 1));
                tools.add(cmd(listening ? "⏹ أسمعك" : "🎤", "voice", listening ? 2 : 1));
                tools.add(cmd("ترجمة", "translator", 1.4f));
                tools.add(cmd("حافظة", "history", 1.4f));
                tools.add(cmd("ملصق", "stickers", 1.3f));
                tools.add(cmd("زخرفة", "decor", 1.4f));
                rows.add(tools);
                List<Key> edit = new ArrayList<>();
                edit.add(cmd("الكل", "all", 1));
                edit.add(cmd("نسخ", "copy", 1));
                edit.add(cmd("قص", "cut", 1));
                edit.add(cmd("لصق", "paste", 1));
                edit.add(cmd("◀", "left", 1));
                edit.add(cmd("▶", "right", 1));
                edit.add(cmd("↩", "undo", 1));
                edit.add(cmd("✖ الكل", "clear", 1.5f));
                rows.add(edit);
            } else {
                List<Key> handle = new ArrayList<>();
                handle.add(cmd("▼ إظهار القائمة", "showTools", 1));
                rows.add(handle);
            }

            if (page < 3 && p.getBoolean("numbers", true)) row("1 2 3 4 5 6 7 8 9 0");

            List<Key> last;
            if (page == 1) {
                row("@ # $ % & - + ( ) /");
                row("* × ÷ \" ' : ; ! ؟ ، ؛ =");
                last = row("_ \\ | ~ < > [ ]");
                last.add(0, cmd("٢/١", "more", 1.5f));
            } else if (page == 2) {
                row("١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠");
                row("َ ً ُ ٌ ِ ٍ ْ ّ ـ");
                last = row("{ } ^ € £ ¥ « »");
                last.add(0, cmd("١/٢", "sym", 1.5f));
            } else if (page == 7) {
                List<Clips.Item> clips = Clips.load(getContext());
                int pages = Math.max(1, (clips.size() + 3) / 4);
                clipPage = (clipPage + pages) % pages;
                for (int n = clipPage * 4; n < Math.min(clips.size(), clipPage * 4 + 4); n++) {
                    List<Key> line = new ArrayList<>();
                    line.add(new Key("📌", "p:" + n, 1, !clips.get(n).pinned));
                    String text = clips.get(n).text;
                    line.add(new Key(text.length() > 200 ? text.substring(0, 200) : text, "h:" + n, 7, false));
                    line.add(new Key("✕", "x:" + n, 1, true));
                    rows.add(line);
                }
                if (clips.isEmpty()) {
                    List<Key> none = new ArrayList<>();
                    none.add(cmd("الحافظة فارغة، انسخ نصاً ليظهر هنا", "none", 1));
                    rows.add(none);
                }
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("‹", "clipPrev", 2));
                last.add(cmd((clipPage + 1) + " / " + pages, "none", 1));
                last.add(cmd("›", "clipNext", 2));
            } else if (page == 6) {
                String from = p.getString("from", "ar"), to = p.getString("to", "en");
                List<Key> head = new ArrayList<>();
                head.add(new Key("من: " + Translate.name(from), "c:pickFrom", 2, !pickSource));
                head.add(cmd("⇄", "swap", 1));
                head.add(new Key("إلى: " + Translate.name(to), "c:pickTo", 2, pickSource));
                rows.add(head);
                List<String> codes = Translate.languages();
                int pages = Math.max(1, (codes.size() + 11) / 12);
                langPage = (langPage + pages) % pages;
                String chosen = pickSource ? from : to;
                last = null;
                for (int i = 0; i < 12; i++) {
                    if (i % 4 == 0) { last = new ArrayList<>(); rows.add(last); }
                    int n = langPage * 12 + i;
                    last.add(n < codes.size()
                            ? new Key(Translate.name(codes.get(n)), "l:" + codes.get(n), 1, !codes.get(n).equals(chosen))
                            : new Key("", "c:none", 1, true));
                }
                // "none" keys here must not be mistaken for tall sticker rows
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("‹", "langPrev", 1));
                last.add(cmd("ترجم النص", "translate", 2));
                last.add(new Key(p.getBoolean("live", false) ? "مباشر ✓" : "مباشر", "c:live", 2,
                        !p.getBoolean("live", false)));
                last.add(cmd("›", "langNext", 1));
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("Google Translate · " + (langPage + 1) + "/" + pages, "none", 1));
            } else if (page == 5) {
                int mode = p.getInt("decor", 0);
                int styles = Decor.NAMES.length, total = styles + Decor.FRAMES.length;
                int pages = (total + 11) / 12;
                decorPage = (decorPage + pages) % pages;
                for (int i = 0; i < 12; i++) {
                    if (i % 3 == 0) rows.add(new ArrayList<>());
                    int n = decorPage * 12 + i;
                    Key key;
                    if (n < styles) {
                        String sample = n == 0 ? Decor.NAMES[0] : Decor.sample(n) + " " + Decor.NAMES[n];
                        key = new Key(sample, "d:" + n, 1, n != mode);
                    } else if (n < total) {
                        String[] f = Decor.FRAMES[n - styles];
                        key = new Key(f[0].trim() + " " + f[1].trim(), "f:" + (n - styles), 1, false);
                    } else {
                        key = new Key("", "c:none", 1, true);
                    }
                    rows.get(rows.size() - 1).add(key);
                }
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("‹", "decorPrev", 2));
                last.add(cmd((decorPage + 1) + " / " + pages, "none", 1));
                last.add(cmd("›", "decorNext", 2));
            } else if (page == 4) {
                List<Key> tabs = new ArrayList<>();
                for (int i = 0; i < Stickers.TABS.length; i++) {
                    tabs.add(new Key(Stickers.TABS[i], "g:" + i, 1, i != tab));
                }
                rows.add(tabs);
                List<String> ids = Stickers.list(getContext(), tab);
                int pages = Math.max(1, (ids.size() + 7) / 8);
                stickerPage = (stickerPage + pages) % pages;
                for (int r = 0; r < 2; r++) {
                    List<Key> line = new ArrayList<>();
                    for (int i = 0; i < 4; i++) {
                        int n = stickerPage * 8 + r * 4 + i;
                        line.add(n < ids.size() ? new Key("", "s:" + ids.get(n), 1, false)
                                : new Key("", "c:blank", 1, false));
                    }
                    rows.add(line);
                }
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("‹ السابق", "prev", 2));
                last.add(cmd((stickerPage + 1) + " / " + pages, "none", 1));
                last.add(cmd("التالي ›", "next", 2));
            } else if (page == 3) {
                List<Key> tabs = new ArrayList<>();
                for (int i = 0; i < Emojis.TABS.length; i++) {
                    tabs.add(new Key(Emojis.TABS[i], "e:" + i, 1, i != emojiTab));
                }
                rows.add(tabs);
                String[] all = Emojis.list(emojiTab);
                int pages = Math.max(1, (all.length + 31) / 32);
                emojiPage = (emojiPage + pages) % pages;
                for (int i = 0; i < 32; i++) {
                    if (i % 8 == 0) rows.add(new ArrayList<>());
                    int n = emojiPage * 32 + i;
                    rows.get(rows.size() - 1).add(n < all.length ? text(all[n]) : new Key("", "c:none", 1, false));
                }
                last = new ArrayList<>();
                rows.add(last);
                last.add(cmd("‹", "emojiPrev", 2));
                last.add(cmd((emojiPage + 1) + " / " + pages, "none", 1));
                last.add(cmd("›", "emojiNext", 2));
            } else if (arabic) {
                row("ض ص ث ق ف غ ع ه خ ح ج");
                row("ش س ي ب ل ا ت ن م ك ط");
                last = row("ذ ء ؤ ر ى ة و ز ظ د");
            } else {
                row("q w e r t y u i o p");
                row("a s d f g h j k l");
                last = row("z x c v b n m");
                last.add(0, cmd(shift ? "⬆" : "⇧", "shift", 1.5f));
            }
            if (page < 3) {
                last.add(cmd("⌫", "delete", 1.5f));
            } else if (page <= 5) {
                // emoji, sticker and decoration pages get both delete keys next to the arrows
                last.add(cmd("⌫", "delete", 1.5f));
                last.add(cmd("✖ الكل", "clear", 1.8f));
            }

            List<Key> bottom = new ArrayList<>();
            bottom.add(cmd(page == 0 ? "؟123" : arabic ? "أبج" : "ABC", page == 0 ? "sym" : "letters", 1.5f));
            bottom.add(cmd("🌐", "lang", 1));
            String quick = p.getString("quick", "،");
            bottom.add(text(quick.isEmpty() ? "،" : quick));
            bottom.add(new Key(arabic ? "العربية" : "English", "t: ", 4, false));
            bottom.add(text("."));
            bottom.add(cmd("☺", "emoji", 1));
            bottom.add(cmd("⏎", "enter", 1.5f));
            rows.add(bottom);
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            float rowH = p.getInt("height", 50) * dp;
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(units() * rowH + 8 * dp));
        }

        // sticker rows are taller than key rows
        private static float tall(List<Key> r) {
            String c = r.get(0).code;
            if (c.equals("c:showTools")) return 0.6f;
            if (c.equals("c:hideTools") || c.equals("c:all")) return 0.75f;
            if (r.size() > 1 && (r.get(1).code.equals("b:") || r.get(1).code.startsWith("h:"))) return 1.5f;
            return c.startsWith("s:") || c.equals("c:blank") ? 1.8f : 1f;
        }

        private float units() {
            float n = 0;
            for (List<Key> r : rows) n += tall(r);
            return n;
        }

        private void layoutKeys() {
            float unitH = (getHeight() - 8 * dp) / units();
            float y = 4 * dp;
            for (List<Key> r : rows) {
                float rowH = unitH * tall(r);
                float total = 0;
                for (Key k : r) total += k.weight;
                float unit = (getWidth() - 4 * dp) / Math.max(total, 1);
                float x = 2 * dp;
                for (Key k : r) {
                    k.r.set(x + 2 * dp, y + 3 * dp, x + unit * k.weight - 2 * dp, y + rowH - 3 * dp);
                    x += unit * k.weight;
                }
                y += rowH;
            }
        }

        private int rgb(float x, float y) {
            float speed = p.getInt("speed", 40);
            float t = (SystemClock.uptimeMillis() % 1000000L) * speed / 400f;
            float hue = (x / Math.max(getWidth(), 1) * 240 + y / dp * 0.5f + t) % 360;
            return Color.HSVToColor(new float[]{hue, 0.85f, 1f});
        }

        @Override protected void onDraw(Canvas c) {
            int[] th = Prefs.THEMES[Math.min(p.getInt("theme", 0), Prefs.THEMES.length - 1)];
            boolean glow = p.getBoolean("rgb", true);
            float radius = p.getInt("radius", 10) * dp;
            layoutKeys();
            int shape = p.getInt("shape", 0);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, 0, getWidth(), getHeight(), th[0], th[5], Shader.TileMode.CLAMP));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(null);
            int keyAlpha = 100;
            if (photo != null) {
                // centre-crop the photo, then dim it so letters stay readable
                float scale = Math.max(getWidth() / (float) photo.getWidth(), getHeight() / (float) photo.getHeight());
                int sw = Math.round(getWidth() / scale), sh = Math.round(getHeight() / scale);
                int sx = (photo.getWidth() - sw) / 2, sy = (photo.getHeight() - sh) / 2;
                c.drawBitmap(photo, new Rect(sx, sy, sx + sw, sy + sh), new Rect(0, 0, getWidth(), getHeight()), paint);
                paint.setColor(Color.argb(p.getInt("dim", 30) * 255 / 100, 0, 0, 0));
                c.drawRect(0, 0, getWidth(), getHeight(), paint);
                keyAlpha = p.getInt("opacity", 70);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            for (List<Key> r : rows) {
                for (Key k : r) {
                    boolean sticker = k.code.startsWith("s:");
                    outline(k.r, sticker ? 0 : shape, radius);
                    paint.setStyle(Paint.Style.FILL);
                    if (shape == 8 && !sticker && k != pressed) {
                        // raised key: darker base under the face
                        paint.setColor(0x80000000);
                        path.offset(0, 3 * dp);
                        c.drawPath(path, paint);
                        path.offset(0, -3 * dp);
                    }
                    if (k == pressed || shape != 10 || sticker) {
                        int fill = k == pressed ? th[4] : k.special ? th[2] : th[1];
                        paint.setColor(fill);
                        if (k != pressed) paint.setAlpha(Color.alpha(fill) * keyAlpha / 100);
                        c.drawPath(path, paint);
                    }
                    if (shape != 10) {
                        if (glow) {
                            int color = rgb(k.r.centerX(), k.r.centerY());
                            paint.setStyle(Paint.Style.STROKE);
                            paint.setStrokeWidth(4 * dp);
                            paint.setColor((color & 0x00FFFFFF) | 0x44000000);
                            c.drawPath(path, paint);
                            paint.setStrokeWidth(1.3f * dp);
                            paint.setColor(color);
                            c.drawPath(path, paint);
                        } else if (th[6] != 0) {
                            paint.setStyle(Paint.Style.STROKE);
                            paint.setStrokeWidth(1.3f * dp);
                            paint.setColor(th[6]);
                            c.drawPath(path, paint);
                        }
                    }
                    int custom = p.getInt("textColor", 0);
                    int textColor = custom != 0 ? custom
                            : shape == 10 && glow ? rgb(k.r.centerX(), k.r.centerY()) : th[3];
                    if (k.code.equals("b:") || k.code.startsWith("h:")) paragraph(c, k.label, k.r, textColor);
                    else if (sticker) drawSticker(c, k);
                    else label(c, k.label, k.r, textColor, k.special ? 15 : 21);
                }
            }
            if (alts != null && pressed != null) {
                paint.setColor(th[4]);
                c.drawRoundRect(altBox, radius, radius, paint);
                float w = altBox.width() / alts.length;
                for (int i = 0; i < alts.length; i++) {
                    RectF cell = new RectF(altBox.left + i * w, altBox.top, altBox.left + (i + 1) * w, altBox.bottom);
                    if (i == altIndex) {
                        paint.setColor(th[0]);
                        c.drawRoundRect(cell, radius, radius, paint);
                    }
                    label(c, alts[i], cell, i == altIndex ? th[3] : th[0], 22);
                }
            }
            if (glow && isShown()) postInvalidateDelayed(33);
        }

        private void paragraph(Canvas c, String s, RectF r, int color) {
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(color);
            tp.setTextSize(14 * dp);
            int width = Math.max(1, (int) (r.width() - 12 * dp));
            StaticLayout text = StaticLayout.Builder.obtain(s, 0, s.length(), tp, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build();
            c.save();
            c.clipRect(r);
            c.translate(r.left + 6 * dp, r.centerY() - text.getHeight() / 2f);
            text.draw(c);
            c.restore();
        }

        /** Builds the outline of one key into "path". */
        private void outline(RectF r, int shape, float radius) {
            path.reset();
            float l = r.left, t = r.top, rt = r.right, b = r.bottom;
            float cx = r.centerX(), cy = r.centerY();
            float cut = Math.min(r.width(), r.height()) * 0.28f;
            switch (shape) {
                case 1:
                    path.addRect(r, Path.Direction.CW);
                    break;
                case 2:
                    path.addRoundRect(r, r.height() / 2, r.height() / 2, Path.Direction.CW);
                    break;
                case 3: {
                    // circle for narrow keys, capsule for wide ones
                    float d = Math.min(r.width(), r.height());
                    float w = r.width() > r.height() * 1.3f ? r.width() : d;
                    path.addRoundRect(new RectF(cx - w / 2, cy - d / 2, cx + w / 2, cy + d / 2),
                            d / 2, d / 2, Path.Direction.CW);
                    break;
                }
                case 4:
                    path.moveTo(l, cy);
                    path.lineTo(l + cut, t);
                    path.lineTo(rt - cut, t);
                    path.lineTo(rt, cy);
                    path.lineTo(rt - cut, b);
                    path.lineTo(l + cut, b);
                    path.close();
                    break;
                case 5:
                    path.moveTo(l + cut, t);
                    path.lineTo(rt - cut, t);
                    path.lineTo(rt, t + cut);
                    path.lineTo(rt, b - cut);
                    path.lineTo(rt - cut, b);
                    path.lineTo(l + cut, b);
                    path.lineTo(l, b - cut);
                    path.lineTo(l, t + cut);
                    path.close();
                    break;
                case 6: {
                    float big = cut * 1.8f;
                    path.addRoundRect(r, new float[]{big, big, 0, 0, big, big, 0, 0}, Path.Direction.CW);
                    break;
                }
                case 7: {
                    float top = Math.min(r.width(), r.height()) / 2, low = 4 * dp;
                    path.addRoundRect(r, new float[]{top, top, top, top, low, low, low, low}, Path.Direction.CW);
                    break;
                }
                case 9: {
                    float lean = 4 * dp;
                    path.moveTo(l + lean, t);
                    path.lineTo(rt + lean / 2, t);
                    path.lineTo(rt - lean, b);
                    path.lineTo(l - lean / 2, b);
                    path.close();
                    break;
                }
                default:
                    path.addRoundRect(r, radius, radius, Path.Direction.CW);
            }
        }

        private void drawSticker(Canvas c, Key k) {
            String id = k.code.substring(2);
            Bitmap b = thumbs.get(id);
            if (b == null) {
                b = Stickers.render(getContext(), id, 220);
                if (b == null) return;
                thumbs.put(id, b);
            }
            float half = Math.min(k.r.width(), k.r.height()) / 2 - 2 * dp;
            RectF dst = new RectF(k.r.centerX() - half, k.r.centerY() - half,
                    k.r.centerX() + half, k.r.centerY() + half);
            c.drawBitmap(b, null, dst, paint);
        }

        private void label(Canvas c, String s, RectF r, int color, int size) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setTypeface(font);
            float wanted = size * dp * p.getInt("textSize", 100) / 100f;
            paint.setTextSize(Math.min(wanted, r.height() * 0.75f));
            paint.setTextScaleX(p.getInt("textWidth", 100) / 100f);
            int thick = p.getInt("thickness", 0);
            if (thick > 0) {
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeWidth(thick * 0.2f * dp);
            }
            float w = paint.measureText(s);
            if (w > r.width() * 0.9f) paint.setTextSize(paint.getTextSize() * r.width() * 0.9f / w);
            c.drawText(s, r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setTextScaleX(1f);
            paint.setStyle(Paint.Style.FILL);
        }

        private static String altsFor(String s) {
            switch (s) {
                case "ا": return "أ إ آ ٱ";
                case "ل": return "لا لأ لإ لآ";
                case "ي": return "ئ ى";
                case "ء": return "ئ ؤ أ";
                case "ه": return "ة ﷲ";
                case "ك": return "گ";
                case "ب": return "پ";
                case "ج": return "چ";
                case "ف": return "ڤ";
                case "e": return "é è ê";
                case "a": return "à á â ä";
                case "o": return "ô ö ó";
                case "u": return "ù û ü";
                case ".": return "؟ ! … ، ؛";
                default: return null;
            }
        }

        private Key keyAt(float x, float y) {
            Key best = null;
            float bestD = Float.MAX_VALUE;
            for (List<Key> r : rows) {
                for (Key k : r) {
                    float dx = Math.max(Math.max(k.r.left - x, x - k.r.right), 0);
                    float dy = Math.max(Math.max(k.r.top - y, y - k.r.bottom), 0);
                    float d = dx * dx + dy * dy;
                    if (d < bestD) { bestD = d; best = k; }
                }
            }
            return best;
        }

        private void onLong() {
            if (pressed == null || !pressed.code.startsWith("t:")) return;
            String a = altsFor(pressed.code.substring(2));
            if (a == null) return;
            alts = a.split(" ");
            altIndex = 0;
            float w = Math.min(46 * dp * alts.length, getWidth());
            float left = Math.max(0, Math.min(pressed.r.centerX() - w / 2, getWidth() - w));
            float top = Math.max(0, pressed.r.top - pressed.r.height() - 8 * dp);
            altBox.set(left, top, left + w, top + pressed.r.height());
            invalidate();
        }

        private void cancelPress() {
            removeCallbacks(longPress);
            removeCallbacks(repeat);
            pressed = null;
            alts = null;
            pointer = -1;
        }

        @Override protected void onDetachedFromWindow() {
            cancelPress();
            super.onDetachedFromWindow();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            int i = e.getActionIndex();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
                // fast typing: commit the previous finger before starting the next
                if (pressed != null) release();
                pointer = e.getPointerId(i);
                downX = e.getX(i);
                consumed = false;
                pressed = keyAt(e.getX(i), e.getY(i));
                if (pressed == null) return true;
                if (p.getBoolean("vibrate", true)) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (p.getBoolean("sound", true)) {
                    sounds.play(p.getInt("soundType", 0), p.getInt("volume", 70),
                            pressed.code.equals("t: ") || pressed.code.equals("c:enter"));
                }
                if (pressed.code.equals("c:delete")) {
                    listener.onCommand("delete");
                    consumed = true;
                    postDelayed(repeat, 600);
                } else {
                    postDelayed(longPress, 350);
                }
            } else if (a == MotionEvent.ACTION_MOVE && pressed != null) {
                int idx = e.findPointerIndex(pointer);
                if (idx < 0) return true;
                float x = e.getX(idx);
                if (alts != null) {
                    int n = (int) ((x - altBox.left) / (altBox.width() / alts.length));
                    altIndex = Math.max(0, Math.min(n, alts.length - 1));
                } else if (pressed.code.equals("t: ") && Math.abs(x - downX) > 18 * dp) {
                    // swipe on space moves the cursor
                    removeCallbacks(longPress);
                    listener.onCommand(x > downX ? "right" : "left");
                    downX = x;
                    consumed = true;
                }
            } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP)
                    && e.getPointerId(i) == pointer) {
                release();
            } else if (a == MotionEvent.ACTION_CANCEL) {
                cancelPress();
            }
            invalidate();
            return true;
        }

        private void release() {
            Key k = pressed;
            String alt = alts != null ? alts[altIndex] : null;
            boolean skip = consumed;
            cancelPress();
            if (k == null || skip) return;
            String value = k.code.substring(2);
            if (alt != null) {
                listener.onType(alt);
            } else if (k.code.startsWith("s:")) {
                listener.onSticker(value);
            } else if (k.code.startsWith("g:")) {
                tab = Integer.parseInt(value);
                stickerPage = 0;
                build();
            } else if (k.code.startsWith("m:")) {
                listener.onMacro(value);
            } else if (k.code.startsWith("h:")) {
                List<Clips.Item> clips = Clips.load(getContext());
                int n = Integer.parseInt(value);
                if (n < clips.size()) {
                    listener.onMacroText(clips.get(n).text);
                    page = 0;
                    build();
                }
            } else if (k.code.startsWith("p:")) {
                Clips.togglePin(getContext(), Integer.parseInt(value));
                build();
            } else if (k.code.startsWith("x:")) {
                Clips.remove(getContext(), Integer.parseInt(value));
                build();
            } else if (k.code.startsWith("l:")) {
                p.edit().putString(pickSource ? "from" : "to", value).apply();
                build();
            } else if (k.code.startsWith("e:")) {
                emojiTab = Integer.parseInt(value);
                emojiPage = 0;
                build();
            } else if (k.code.startsWith("d:")) {
                p.edit().putInt("decor", Integer.parseInt(value)).commit();
                page = 0;
                build();
            } else if (k.code.startsWith("f:")) {
                listener.onFrame(Integer.parseInt(value));
            } else if (k.code.startsWith("t:")) {
                listener.onType(value);
                if (shift) { shift = false; build(); }
            } else {
                switch (value) {
                    case "shift": shift = !shift; break;
                    case "lang": arabic = !arabic; page = 0; shift = false; break;
                    case "sym": page = 1; break;
                    case "more": page = 2; break;
                    case "emoji": page = 3; break;
                    case "letters": page = 0; break;
                    case "stickers": page = 4; break;
                    case "decor": page = 5; break;
                    case "translator": page = 6; pickSource = false; break;
                    case "pickFrom": pickSource = true; break;
                    case "pickTo": pickSource = false; break;
                    case "swap": {
                        String from = p.getString("from", "ar"), to = p.getString("to", "en");
                        p.edit().putString("from", to).putString("to", from).apply();
                        break;
                    }
                    case "langPrev": langPage--; break;
                    case "langNext": langPage++; break;
                    case "blank": return;
                    case "hideTools": p.edit().putBoolean("tools", false).commit(); break;
                    case "showTools": p.edit().putBoolean("tools", true).commit(); break;
                    case "emojiPrev": emojiPage--; break;
                    case "emojiNext": emojiPage++; break;
                    case "decorPrev": decorPage--; break;
                    case "decorNext": decorPage++; break;
                    case "history": page = 7; clipPage = 0; break;
                    case "clipPrev": clipPage--; break;
                    case "clipNext": clipPage++; break;
                    case "live": page = 0; build(); listener.onLive(); return;
                    case "closeBar": listener.onCloseBar(); return;
                    case "speak": listener.onSpeak(); return;
                    case "translate": listener.onTranslate(); return;
                    case "prev": stickerPage--; break;
                    case "next": stickerPage++; break;
                    case "none": return;
                    case "voice": listener.onVoice(arabic); return;
                    default: listener.onCommand(value); return;
                }
                build();
            }
        }
    }

    public static class NoorIme extends InputMethodService implements KeyboardView.Listener {
        private KeyboardView view;
        private SpeechRecognizer recognizer;

        // live translation: what was typed (draft) and its translation shown as composing text
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final StringBuilder draft = new StringBuilder();
        private String translatedFor = "";
        private boolean composing;
        private int seq;
        private String incoming; // translation of copied text
        private TextToSpeech tts;
        private boolean ttsReady;
        private final Runnable liveRun = () -> liveTranslate(false);
        private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::clipChanged;

        private boolean live() {
            return Prefs.get(this).getBoolean("live", false) && !isPassword();
        }

        @Override public void onLive() {
            boolean on = !Prefs.get(this).getBoolean("live", false);
            if (!on) finishDraft();
            Prefs.get(this).edit().putBoolean("live", on).apply();
            incoming = null;
            showBar();
        }

        @Override public void onCloseBar() {
            if (incoming != null) {
                incoming = null;
                showBar();
            } else if (Prefs.get(this).getBoolean("live", false)) {
                onLive();
            }
        }

        private void showBar() {
            if (view == null) return;
            SharedPreferences prefs = Prefs.get(this);
            if (!live()) {
                view.setBar(null);
            } else if (incoming != null) {
                view.setBar(incoming);
            } else if (draft.length() > 0) {
                String d = draft.toString();
                view.setBar(d.length() > 90 ? "…" + d.substring(d.length() - 90) : d);
            } else {
                view.setBar("مباشر: " + Translate.name(prefs.getString("from", "ar"))
                        + " ← " + Translate.name(prefs.getString("to", "en")));
            }
        }

        private void draftChanged() {
            incoming = null;
            seq++;
            handler.removeCallbacks(liveRun);
            if (draft.length() == 0) {
                InputConnection ic = getCurrentInputConnection();
                composing = false;
                translatedFor = "";
                if (ic != null) {
                    ic.setComposingText("", 1);
                    ic.finishComposingText();
                }
            } else {
                handler.postDelayed(liveRun, 450);
            }
            showBar();
        }

        private void liveTranslate(boolean thenFinish) {
            SharedPreferences prefs = Prefs.get(this);
            String text = draft.toString();
            String from = prefs.getString("from", "ar"), to = prefs.getString("to", "en");
            if (text.trim().isEmpty()) return;
            int mine = ++seq;
            Translate.Done done = result -> {
                InputConnection ic = getCurrentInputConnection();
                if (mine != seq || ic == null) return; // the draft changed meanwhile
                if (result == null) {
                    toast("تعذرت الترجمة، تأكد من الإنترنت");
                    return;
                }
                composing = true;
                translatedFor = text;
                ic.setComposingText(result, 1);
                if (thenFinish) finishDraft();
            };
            if (from.equals(to)) done.done(text);
            else Translate.run(text, from, to, done);
        }

        // keeps what is in the field; if nothing was translated yet, keeps the original
        private void finishDraft() {
            handler.removeCallbacks(liveRun);
            seq++;
            InputConnection ic = getCurrentInputConnection();
            String d = draft.toString();
            boolean shown = composing;
            draft.setLength(0);
            composing = false;
            translatedFor = "";
            if (ic != null && !d.isEmpty()) {
                if (!shown) ic.commitText(d, 1);
                else ic.finishComposingText();
            }
            showBar();
        }

        private void dropDraft() {
            handler.removeCallbacks(liveRun);
            seq++;
            draft.setLength(0);
            composing = false;
            translatedFor = "";
        }

        @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd,
                int candStart, int candEnd) {
            super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candStart, candEnd);
            if (!composing) return;
            if (candStart == -1 && candEnd == -1) {
                dropDraft(); // the app cleared the field, for example after sending
                showBar();
            } else if (newStart != candEnd || newEnd != candEnd) {
                finishDraft(); // the user moved the cursor
            }
        }

        private void watchClipboard(boolean on) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null) return;
            cm.removePrimaryClipChangedListener(clipListener);
            if (on) cm.addPrimaryClipChangedListener(clipListener);
        }

        private void clipChanged() {
            saveClip();
            readClipboard();
        }

        // never stores items marked sensitive, or anything while in a password field
        private void saveClip() {
            if (!Prefs.get(this).getBoolean("history", true) || isPassword()) return;
            EditorInfo info = getCurrentInputEditorInfo();
            // private (incognito) fields ask keyboards not to remember anything
            if (info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return;
            CharSequence text = clipText();
            if (text != null && text.length() <= 5000) Clips.add(this, text.toString());
        }

        private CharSequence clipText() {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            ClipDescription info = clip.getDescription();
            if (info != null && info.getExtras() != null
                    && info.getExtras().getBoolean("android.content.extra.IS_SENSITIVE")) return null;
            CharSequence text = clip.getItemAt(0).getText();
            return text == null || text.toString().trim().isEmpty() ? null : text;
        }

        // copied messages are translated the other way round; only while the keyboard is open
        private void readClipboard() {
            if (!live() || !isInputViewShown()) return;
            CharSequence text = clipText();
            if (text == null || text.length() > 2000) return;
            SharedPreferences prefs = Prefs.get(this);
            String from = prefs.getString("to", "en"), to = prefs.getString("from", "ar");
            if (from.equals(to)) return;
            Translate.run(text.toString(), from, to, result -> {
                if (result == null || !live()) return;
                incoming = result;
                showBar();
            });
        }

        // reads the translation aloud
        @Override public void onSpeak() {
            SharedPreferences prefs = Prefs.get(this);
            String text = incoming;
            String lang = prefs.getString("from", "ar");
            if (text == null) {
                InputConnection ic = getCurrentInputConnection();
                CharSequence before = ic == null ? null : ic.getTextBeforeCursor(2000, 0);
                text = before == null ? "" : before.toString();
                lang = prefs.getString("to", "en");
            }
            if (text.trim().isEmpty() || isPassword()) return;
            final String say = text, code = lang;
            if (ttsReady) {
                speak(say, code);
            } else if (tts == null) {
                tts = new TextToSpeech(this, status -> {
                    ttsReady = status == TextToSpeech.SUCCESS;
                    if (ttsReady) speak(say, code);
                    else toast("القراءة الصوتية غير متوفرة");
                });
            }
        }

        private void speak(String text, String code) {
            if (tts.setLanguage(new Locale(code)) < TextToSpeech.LANG_AVAILABLE) {
                toast("لا يوجد صوت لهذه اللغة في هاتفك");
                return;
            }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "miftah");
        }
        private boolean translating;
        private String cleared = ""; // last text removed by "clear all", kept in memory only
        private int clearedSession;
        private int session; // changes whenever the text field changes

        // translates the selection, or else the text before the cursor
        @Override public void onTranslate() {
            stopVoice();
            finishDraft();
            InputConnection ic = getCurrentInputConnection();
            if (ic == null || translating) return;
            if (isPassword()) {
                toast("الترجمة متوقفة في حقول كلمة المرور");
                return;
            }
            SharedPreferences prefs = Prefs.get(this);
            String from = prefs.getString("from", "ar"), to = prefs.getString("to", "en");
            CharSequence selected = ic.getSelectedText(0);
            boolean hasSelection = selected != null && selected.length() > 0;
            CharSequence source = hasSelection ? selected : ic.getTextBeforeCursor(2000, 0);
            if (source == null || source.toString().trim().isEmpty()) {
                toast("اكتب نصاً أولاً");
                return;
            }
            if (from.equals(to)) {
                toast("اختر لغتين مختلفتين");
                return;
            }
            String text = source.toString();
            int started = session;
            translating = true;
            toast("جاري الترجمة… أول مرة تحتاج إنترنت لتنزيل اللغة");
            Translate.run(text, from, to, result -> {
                translating = false;
                InputConnection now = getCurrentInputConnection();
                if (result == null) {
                    toast("تعذرت الترجمة، تأكد من الإنترنت");
                    return;
                }
                if (now == null || started != session) return;
                // never overwrite text that changed while we were waiting
                CharSequence current = hasSelection ? now.getSelectedText(0) : now.getTextBeforeCursor(2000, 0);
                if (current == null || !text.equals(current.toString())) {
                    toast("تغير النص، اضغط ترجم مرة أخرى");
                    return;
                }
                now.beginBatchEdit();
                if (!hasSelection) now.deleteSurroundingText(text.length(), 0);
                now.commitText(result, 1);
                now.endBatchEdit();
            });
        }

        @Override public void onFinishInputView(boolean finishingInput) {
            stopVoice();
            finishDraft();
            watchClipboard(false);
            incoming = null;
            if (tts != null) tts.stop();
            session++;
            super.onFinishInputView(finishingInput);
        }

        @Override public void onDestroy() {
            watchClipboard(false);
            handler.removeCallbacks(liveRun);
            if (tts != null) tts.shutdown();
            stopVoice();
            super.onDestroy();
        }

        @Override public void onVoice(boolean arabic) {
            if (recognizer != null) {
                recognizer.stopListening(); // the final result still arrives
                return;
            }
            if (isPassword()) {
                toast("الصوت متوقف في حقول كلمة المرور");
                return;
            }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                toast("اسمح بالميكروفون من الإعدادات");
                onCommand("settings");
                return;
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                toast("خدمة التعرف على الصوت غير متوفرة في هاتفك");
                return;
            }
            startVoice(arabic ? "ar-IQ" : "en-US", 0);
        }

        // the phone's default service first, then every other installed one
        private List<ComponentName> voiceServices() {
            List<ComponentName> list = new ArrayList<>();
            list.add(null);
            for (ResolveInfo r : getPackageManager().queryIntentServices(
                    new Intent("android.speech.RecognitionService"), 0)) {
                ComponentName name = new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
                if (r.serviceInfo.packageName.startsWith("com.google.")) list.add(1, name);
                else list.add(name);
            }
            return list;
        }

        // last resort: hand over to an installed voice typing keyboard
        private boolean switchToVoiceKeyboard() {
            if (Build.VERSION.SDK_INT < 28) return false;
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                String id = info.getId();
                if (id.startsWith("com.google.android.googlequicksearchbox/")
                        || id.startsWith("com.google.android.tts/")) {
                    switchInputMethod(id);
                    return true;
                }
            }
            return false;
        }

        private void startVoice(final String language, final int service) {
            final List<ComponentName> services = voiceServices();
            ComponentName chosen = services.get(service);
            recognizer = chosen == null ? SpeechRecognizer.createSpeechRecognizer(this)
                    : SpeechRecognizer.createSpeechRecognizer(this, chosen);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onPartialResults(Bundle b) {
                    InputConnection ic = getCurrentInputConnection();
                    String text = best(b);
                    if (!live() && ic != null && text != null) ic.setComposingText(text, 1);
                }
                @Override public void onResults(Bundle b) {
                    InputConnection ic = getCurrentInputConnection();
                    String text = best(b);
                    if (live()) {
                        stopVoice();
                        if (text != null) onText(text + " ");
                        return;
                    }
                    if (ic != null && text != null) ic.commitText(text + " ", 1);
                    stopVoice();
                }
                @Override public void onError(int error) {
                    stopVoice();
                    // 12 and 13: the dialect is not supported or not downloaded
                    if ((error == 12 || error == 13) && language.equals("ar-IQ")) {
                        startVoice("ar-SA", service);
                        return;
                    }
                    // 5, 11, 12, 13: this service cannot be used, so try the next one
                    if (error == 5 || error == 11 || error == 12 || error == 13) {
                        if (service + 1 < services.size()) {
                            handler.postDelayed(() -> {
                                if (recognizer == null && isInputViewShown()) startVoice(language, service + 1);
                            }, 300);
                            return;
                        }
                        if (switchToVoiceKeyboard()) return;
                        toast("فعّل «الكتابة بالصوت من Google» من إعدادات لوحة المفاتيح (" + error + ")");
                        return;
                    }
                    toast(voiceError(error));
                }
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int type, Bundle b) { }
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            if (Prefs.get(this).getBoolean("offlineVoice", false)) {
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            }
            recognizer.startListening(intent);
            if (view != null) view.setListening(true);
        }

        private static String voiceError(int error) {
            String why;
            switch (error) {
                case 1:
                case 2: why = "لا يوجد اتصال جيد بالإنترنت"; break;
                case 3: why = "الميكروفون مشغول أو لا يعمل"; break;
                case 4: why = "خطأ من خادم التعرف على الصوت"; break;
                case 6:
                case 7: why = "لم ألتقط كلاماً، تكلم بعد الضغط مباشرة"; break;
                case 8: why = "خدمة الصوت مشغولة، انتظر قليلاً"; break;
                case 9: why = "فعّل إذن الميكروفون لتطبيق Google ولـ Miftah Pro"; break;
                case 12:
                case 13: why = "اللغة العربية غير منزلة في خدمة الصوت"; break;
                default: why = "تعذر التعرف على الصوت";
            }
            return why + " (" + error + ")";
        }

        private static String best(Bundle b) {
            ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return list == null || list.isEmpty() || list.get(0).isEmpty() ? null : list.get(0);
        }

        // keeps whatever was already written
        private void stopVoice() {
            if (recognizer == null) return;
            SpeechRecognizer old = recognizer;
            recognizer = null;
            old.cancel();
            old.destroy();
            InputConnection ic = getCurrentInputConnection();
            if (ic != null && draft.length() == 0) ic.finishComposingText();
            if (view != null) view.setListening(false);
        }

        @Override public View onCreateInputView() {
            if (view != null) view.releaseSounds();
            view = new KeyboardView(this, this);
            return view;
        }

        @Override public void onStartInputView(EditorInfo info, boolean restarting) {
            super.onStartInputView(info, restarting);
            if (!restarting) session++;
            if (view != null) view.reload();
            if (!restarting) dropDraft();
            watchClipboard(true);
            saveClip();
            showBar();
        }

        @Override public boolean onEvaluateFullscreenMode() { return false; }

        @Override public void onText(String s) {
            if (live()) {
                draft.append(s);
                draftChanged();
                return;
            }
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(s, 1);
        }

        @Override public void onType(String s) {
            stopVoice();
            InputConnection ic = getCurrentInputConnection();
            if (ic == null) return;
            int mode = Prefs.get(this).getInt("decor", 0);
            if (mode == 0 || isPassword() || live()) {
                onText(s);
                return;
            }
            onText(Decor.apply(mode, s, mode == 1 ? ic.getTextBeforeCursor(1, 0) : null));
        }

        private boolean isPassword() {
            EditorInfo info = getCurrentInputEditorInfo();
            if (info == null) return false;
            int cls = info.inputType & InputType.TYPE_MASK_CLASS;
            int var = info.inputType & InputType.TYPE_MASK_VARIATION;
            return cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
        }

        // wrap the selection, or insert an empty frame and step inside it
        @Override public void onFrame(int index) {
            finishDraft();
            InputConnection ic = getCurrentInputConnection();
            if (ic == null) return;
            String[] f = Decor.FRAMES[index];
            CharSequence selected = ic.getSelectedText(0);
            if (selected != null && selected.length() > 0) {
                ic.commitText(f[0] + selected + f[1], 1);
                return;
            }
            ic.commitText(f[0] + f[1], 1);
            for (int n = f[1].codePointCount(0, f[1].length()); n > 0; n--) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT);
            }
        }

        @Override public void onMacroText(String s) {
            finishDraft();
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(s, 1);
        }

        @Override public void onMacro(String s) {
            Date now = new Date();
            onText(s.replace("{date}", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now))
                    .replace("{time}", new SimpleDateFormat("HH:mm", Locale.US).format(now)));
        }

        @Override public void onCommand(String cmd) {
            InputConnection ic = getCurrentInputConnection();
            if (cmd.equals("settings")) {
                startActivity(new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (ic == null) return;
            if (cmd.equals("clear")) {
                clearAll(ic);
                return;
            }
            if (cmd.equals("undo")) {
                if (!cleared.isEmpty() && clearedSession == session) ic.commitText(cleared, 1);
                cleared = "";
                return;
            }
            if (draft.length() > 0) {
                if (cmd.equals("delete")) {
                    draft.setLength(draft.offsetByCodePoints(draft.length(), -1));
                    draftChanged();
                    return;
                }
                if (cmd.equals("enter")) {
                    // first Enter completes the translation, the next one sends
                    handler.removeCallbacks(liveRun);
                    if (composing && translatedFor.equals(draft.toString())) finishDraft();
                    else liveTranslate(true);
                    return;
                }
                finishDraft();
            }
            switch (cmd) {
                case "delete": deleteOne(ic); break;
                case "left": sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT); break;
                case "right": sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT); break;
                case "all": ic.performContextMenuAction(android.R.id.selectAll); break;
                case "copy": ic.performContextMenuAction(android.R.id.copy); break;
                case "cut": ic.performContextMenuAction(android.R.id.cut); break;
                case "paste": ic.performContextMenuAction(android.R.id.paste); break;
                case "enter": enter(ic); break;
                default: break;
            }
        }

        private void clearAll(InputConnection ic) {
            stopVoice();
            dropDraft();
            ic.finishComposingText();
            CharSequence before = ic.getTextBeforeCursor(100000, 0);
            CharSequence selected = ic.getSelectedText(0);
            CharSequence after = ic.getTextAfterCursor(100000, 0);
            String b = before == null ? "" : before.toString();
            String m = selected == null ? "" : selected.toString();
            String a = after == null ? "" : after.toString();
            if (b.isEmpty() && m.isEmpty() && a.isEmpty()) return;
            cleared = isPassword() ? "" : b + m + a;
            clearedSession = session;
            ic.beginBatchEdit();
            if (!m.isEmpty()) ic.commitText("", 1);
            ic.deleteSurroundingText(b.length(), a.length());
            ic.endBatchEdit();
            showBar();
        }

        // a decorated letter (with its marks or tatweel) goes in a single press
        private void deleteOne(InputConnection ic) {
            CharSequence selected = ic.getSelectedText(0);
            CharSequence before = ic.getTextBeforeCursor(12, 0);
            if ((selected == null || selected.length() == 0) && before != null && before.length() > 0) {
                int start = before.length();
                while (start > 0 && Character.getType(before.charAt(start - 1)) == Character.NON_SPACING_MARK) start--;
                boolean marked = start < before.length();
                if (start > 0) start -= Character.charCount(Character.codePointBefore(before, start));
                boolean stretched = start > 0 && before.charAt(start - 1) == 'ـ'
                        && Character.isLetter(before.charAt(start));
                if (stretched) start--;
                if (marked || stretched) {
                    ic.deleteSurroundingText(before.length() - start, 0);
                    return;
                }
            }
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }

        private void enter(InputConnection ic) {
            EditorInfo info = getCurrentInputEditorInfo();
            int action = info == null ? 0 : info.imeOptions & EditorInfo.IME_MASK_ACTION;
            boolean noAction = info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
            if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action);
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
            }
        }

        @Override public void onSticker(String id) {
            finishDraft();
            InputConnection ic = getCurrentInputConnection();
            EditorInfo info = getCurrentInputEditorInfo();
            if (ic == null || info == null) return;
            boolean png = false, wa = false;
            if (Build.VERSION.SDK_INT >= 25 && info.contentMimeTypes != null) {
                for (String type : info.contentMimeTypes) {
                    if (type.equals("image/webp.wasticker")) wa = true;
                    if (ClipDescription.compareMimeTypes("image/png", type)) png = true;
                }
            }
            Bitmap b = Stickers.render(this, id, 512);
            if (b == null) return;
            String name = "sticker-" + System.currentTimeMillis() + (wa ? ".webp" : ".png");
            File dir = new File(getCacheDir(), "out");
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) {
                for (File f : old) {
                    if (System.currentTimeMillis() - f.lastModified() > 3600000L) f.delete();
                }
            }
            try (OutputStream out = new FileOutputStream(new File(dir, name))) {
                b.compress(wa ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.PNG, wa ? 85 : 100, out);
            } catch (IOException e) {
                toast("تعذر تجهيز الملصق");
                return;
            }
            Uri uri = Uri.parse("content://com.noor.keyboard.stickers/" + name);
            if (Build.VERSION.SDK_INT >= 25 && (png || wa)) {
                String mime = wa ? "image/webp.wasticker" : "image/png";
                InputContentInfo content = new InputContentInfo(uri,
                        new ClipDescription("sticker", new String[]{mime}), null);
                if (ic.commitContent(content, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) return;
            }
            toast("هذا الحقل لا يقبل الملصقات");
        }

        private void toast(String s) {
            Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
        }
    }

    static final class Prefs {
        static final String[] THEME_NAMES = {"ليلي RGB", "فاتح", "نيون", "محيط", "غروب",
                "زجاجي", "بابل", "وردي", "زمردي", "ذهبي أسود",
                "مجرة", "لافندر", "قهوة", "نعناع", "ياقوت", "سماء", "كرز", "رمال",
                "خشبي", "رخام", "كربون", "محيط عميق", "غابة", "فضاء RGB", "ثلج", "بنفسج ملكي", "حلوى", "بطيخ", "ليمون", "ماتريكس", "شفق", "نحاسي", "فيروز عراقي", "عنابي", "رمادي هادئ", "غروب بنفسجي", "أسود صافي", "قوس قزح", "سكري", "أزرق ملكي"};
        // background top, key, special key, text, accent, background bottom, border (0 = none)
        static final int[][] THEMES = {
            {0xFF0E0F13, 0xFF23252D, 0xFF171920, 0xFFFFFFFF, 0xFF5B8CFF, 0xFF0E0F13, 0},
            {0xFFE8EAF0, 0xFFFFFFFF, 0xFFCDD1DC, 0xFF17181C, 0xFF2962FF, 0xFFE8EAF0, 0},
            {0xFF07020F, 0xFF12072A, 0xFF0C041C, 0xFFD9FFFA, 0xFF00897B, 0xFF07020F, 0xFF00F5D4},
            {0xFF061A2B, 0xFF103A57, 0xFF0A2940, 0xFFE3F6FF, 0xFF33C6E8, 0xFF061A2B, 0},
            {0xFF2B0F1E, 0xFF55203A, 0xFF3D162A, 0xFFFFF0E6, 0xFFFF8A4C, 0xFF5A2320, 0},
            {0xFFCFE0FF, 0xD1FFFFFF, 0x80FFFFFF, 0xFF1C1E2B, 0xFF7A8CF0, 0xFFF3D9EE, 0},
            {0xFF0B2A6F, 0xFF13408F, 0xFF082056, 0xFFFFE9A8, 0xFF9A7418, 0xFF0B2A6F, 0xFFD4A63A},
            {0xFFFFD6E8, 0xFFFFFFFF, 0xFFFFB3D1, 0xFF5A1036, 0xFFE0457B, 0xFFFFEAF3, 0},
            {0xFF04261E, 0xFF0B4A3A, 0xFF07362A, 0xFFE6FFF4, 0xFF1FA87A, 0xFF0A3D2F, 0},
            {0xFF0A0A0A, 0xFF1A1A1A, 0xFF111111, 0xFFFFD877, 0xFF8C6B1F, 0xFF1C1608, 0xFFB8902F},
            {0xFF120A2E, 0xB33A2A6E, 0xB3241A4A, 0xFFF1ECFF, 0xFF8E5CFF, 0xFF3B1560, 0},
            {0xFFE9E0FF, 0xFFFFFFFF, 0xFFD3C4F5, 0xFF2E1A5C, 0xFF7E57C2, 0xFFF7F0FF, 0},
            {0xFF2B1B12, 0xFF5A3D2B, 0xFF402A1D, 0xFFFFF1DE, 0xFFA8713F, 0xFF4A2F1F, 0},
            {0xFFD8F5EA, 0xFFFFFFFF, 0xFFB5E8D5, 0xFF0E3B2E, 0xFF1F9D78, 0xFFF0FFF9, 0},
            {0xFF2A0308, 0xFF6B0F1F, 0xFF480A15, 0xFFFFE8EA, 0xFFD32F4A, 0xFF4A0812, 0xFFE8788A},
            {0xFF4A90E2, 0xE6FFFFFF, 0x99FFFFFF, 0xFF0B2545, 0xFF2F6FD0, 0xFFBDE3FF, 0},
            {0xFFFF5F7E, 0xE6FFFFFF, 0x99FFFFFF, 0xFF5C0A1E, 0xFFC2184B, 0xFFFFB199, 0},
            {0xFFE8D5B0, 0xFFFFF8EA, 0xFFD6BD8E, 0xFF4A3618, 0xFF9C7430, 0xFFF4E8CF, 0},
            {0xFF5A2E17, 0xFFC08A5C, 0xFF6B3A22, 0xFFFFF3DD, 0xFFE0831F, 0xFF3B1C0D, 0xFF8A4F2C},
            {0xFFECEAE6, 0xFFFFFFFF, 0xFFDAD6CF, 0xFF2B2A28, 0xFF8A7F70, 0xFFCFCBC4, 0xFFB9B2A6},
            {0xFF141414, 0xFF2B2B2B, 0xFF1C1C1C, 0xFFF5F5F5, 0xFFC62828, 0xFF262626, 0xFF4A4A4A},
            {0xFF001F3F, 0xFF0A4F66, 0xFF063647, 0xFFE0FBFF, 0xFF0A9396, 0xFF005F73, 0},
            {0xFF1B2E1B, 0xFF3F6134, 0xFF2C4625, 0xFFF1F8E9, 0xFF6D8B3C, 0xFF2F4A28, 0},
            {0xFF02010A, 0xFF16132B, 0xFF0D0B1C, 0xFFFFFFFF, 0xFF6C4BFF, 0xFF12082E, 0},
            {0xFFEAF6FF, 0xFFFFFFFF, 0xFFD6ECFC, 0xFF123A5C, 0xFF3A8DDE, 0xFFC7E3FA, 0xFFA9D0F0},
            {0xFF2D0A4E, 0xFF5B2A91, 0xFF3C136A, 0xFFFFF0FF, 0xFFB5179E, 0xFF4A1680, 0xFFD4A6FF},
            {0xFFFFC8DD, 0xFFFFFFFF, 0xFFFFE5EC, 0xFF5A2A55, 0xFFD6568C, 0xFFBDE0FE, 0},
            {0xFF14532D, 0xFFE11D48, 0xFF9F1239, 0xFFFFFFFF, 0xFF22C55E, 0xFF166534, 0xFFBBF7D0},
            {0xFFFFF9C4, 0xFFFFFFFF, 0xFFFFEE58, 0xFF4A4200, 0xFFB58900, 0xFFFFF176, 0},
            {0xFF000000, 0xFF041204, 0xFF020A02, 0xFF39FF14, 0xFF0B6B00, 0xFF001A00, 0xFF1F8F0E},
            {0xFF0F2027, 0xFF24505F, 0xFF173540, 0xFFE8FFF9, 0xFF2A9D8F, 0xFF2C5364, 0},
            {0xFF3E2016, 0xFFA55D38, 0xFF5C301D, 0xFFFFEBD6, 0xFFD08C60, 0xFF7A4128, 0xFFE6A57E},
            {0xFF004D5A, 0xFF0E8F9B, 0xFF036570, 0xFFFFFFFF, 0xFFC99A2E, 0xFF007C89, 0xFFF2C14E},
            {0xFF35050F, 0xFF7D1B30, 0xFF50091A, 0xFFFFE9C7, 0xFFB8860B, 0xFF6A0F24, 0xFFC9A24B},
            {0xFF37414B, 0xFF66727F, 0xFF48535E, 0xFFFFFFFF, 0xFF2F80ED, 0xFF55626F, 0},
            {0xFF42275A, 0xFF8A5A82, 0xFF5E3A62, 0xFFFFF4FA, 0xFFE94E77, 0xFF734B6D, 0},
            {0xFF000000, 0xFF111111, 0xFF080808, 0xFFFFFFFF, 0xFF2962FF, 0xFF000000, 0},
            {0xFF101014, 0xFF1F1F27, 0xFF17171D, 0xFFFFFFFF, 0xFFFF4081, 0xFF101014, 0},
            {0xFFFDF0D5, 0xFFFFFDF7, 0xFFEFD9AE, 0xFF5C4320, 0xFFC0843D, 0xFFF5DEB3, 0xFFD9B77E},
            {0xFF0A1A5C, 0xFF1E46B8, 0xFF102A80, 0xFFFFFFFF, 0xFFD4A017, 0xFF13308F, 0xFF8FB0FF},
        };
        // preset applied when a theme is picked
        static final boolean[] THEME_RGB = {true, false, false, false, false, false, false, false, false, false,
                false, false, false, false, false, false, false, false,
                false, false, false, false, false, true, false, false, false, false, false, false, true, false, false, false, false, false, false, true, false, false};
        static final int[] THEME_SHAPE = {0, 0, 2, 0, 0, 0, 0, 3, 5, 4,
                0, 2, 8, 6, 5, 3, 7, 0,
                8, 0, 5, 2, 6, 4, 3, 7, 2, 0, 0, 1, 0, 5, 7, 8, 0, 9, 10, 3, 6, 0};
        static final int[] THEME_RADIUS = {9, 10, 21, 10, 10, 12, 6, 10, 10, 10,
                12, 10, 10, 10, 10, 10, 10, 8,
                8, 8, 8, 20, 10, 10, 10, 10, 20, 14, 16, 0, 12, 8, 10, 10, 10, 6, 0, 10, 10, 9};

        static final String[] SHAPES = {"مستدير", "مربع", "كبسولة", "دائري", "سداسي", "مثمّن",
                "ورقة شجر", "قوس", "ثلاثي الأبعاد", "مائل", "بدون خلفية"};

        // system families; the entry after the last one is the imported font
        static final String[] FAMILIES = {"sans-serif", "serif", "monospace", "casual", "cursive",
                "sans-serif-condensed", "sans-serif-thin", "sans-serif-light", "sans-serif-medium",
                "sans-serif-black", "serif-monospace", "sans-serif-smallcaps"};
        static final String[] FONT_NAMES = {"افتراضي", "Serif", "Monospace", "Casual", "Cursive",
                "Condensed", "رفيع جداً", "خفيف", "متوسط", "ثقيل", "آلة كاتبة", "Small caps", "خطي المستورد"};
        static final String[] STYLES = {"عادي", "عريض", "مائل", "عريض مائل"};
        static final String[] COLOR_NAMES = {"حسب الثيم", "أبيض", "أسود", "ذهبي", "أحمر", "وردي",
                "بنفسجي", "أزرق", "سماوي", "أخضر", "برتقالي", "أصفر"};
        static final int[] COLORS = {0, 0xFFFFFFFF, 0xFF000000, 0xFFFFC94D, 0xFFFF4D4D, 0xFFFF6FB5,
                0xFFB388FF, 0xFF4D8DFF, 0xFF4DE1FF, 0xFF4CD97B, 0xFFFF9A3D, 0xFFFFEB3B};

        static SharedPreferences get(Context c) {
            return c.getSharedPreferences("noor", Context.MODE_PRIVATE);
        }
    }

    public static class SettingsActivity extends Activity {
        private LinearLayout box;
        private SharedPreferences p;
        private ScrollView page;

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            p = Prefs.get(this);
            box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            int pad = Math.round(20 * getResources().getDisplayMetrics().density);
            box.setPadding(pad, pad, pad, pad);
            ScrollView scroll = new ScrollView(this);
            scroll.setBackgroundColor(0xFFFFF4E6);
            scroll.setFitsSystemWindows(true);
            scroll.addView(box);
            setContentView(scroll);
            int y = getIntent().getIntExtra("scroll", 0);
            scroll.post(() -> scroll.scrollTo(0, y));
            page = scroll;

            title("Miftah Pro");
            button("١. تفعيل الكيبورد", () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
            button("٢. اختيار الكيبورد", () ->
                    ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showInputMethodPicker());
            button("٣. السماح بالميكروفون (للكتابة بالصوت)", () ->
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 10));
            field("اكتب هنا للتجربة", null, "");

            title("ملصقاتي");
            button("أضف ملصقات من صورك", () -> {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(pick, 1);
            });
            button("حذف كل ملصقاتي", () -> new AlertDialog.Builder(this)
                    .setMessage("حذف كل الملصقات التي أضفتها؟")
                    .setPositiveButton("حذف", (d, w) -> {
                        File[] all = Stickers.dir(this).listFiles();
                        if (all != null) for (File f : all) f.delete();
                    })
                    .setNegativeButton("إلغاء", null)
                    .show());

            title("المظهر");
            button("خلفية من الاستوديو", () -> {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("image/*");
                startActivityForResult(pick, 2);
            });
            button("إزالة الخلفية", () -> {
                new File(getFilesDir(), "background.jpg").delete();
                Toast.makeText(this, "أزيلت الخلفية", Toast.LENGTH_SHORT).show();
            });
            slider("تعتيم الخلفية", "dim", 0, 80, 30);
            slider("وضوح الأزرار فوق الصورة", "opacity", 20, 100, 70);
            note("تصاميم الكيبورد: اضغط على التصميم لاختياره");
            gallery();
            note("خط الأزرار");
            choose(Prefs.FONT_NAMES, "font", p.getInt("font", 0), null);
            note("نمط الخط");
            choose(Prefs.STYLES, "style", p.getInt("style", 0), null);
            slider("حجم الخط (تصغير / تكبير)", "textSize", 60, 160, 100);
            slider("عرض الحروف", "textWidth", 70, 140, 100);
            slider("سماكة الخط", "thickness", 0, 10, 0);
            note("لون الخط");
            int color = p.getInt("textColor", 0), selected = 0;
            for (int i = 0; i < Prefs.COLORS.length; i++) if (Prefs.COLORS[i] == color) selected = i;
            choose(Prefs.COLOR_NAMES, "textColor", selected, Prefs.COLORS);
            EditText hex = new EditText(this);
            hex.setHint("أو لون خاص مثل ‎#FF8800");
            box.addView(hex);
            button("تطبيق اللون الخاص", () -> {
                String value = hex.getText().toString().trim();
                if (value.matches("#[0-9a-fA-F]{6}")) {
                    p.edit().putInt("textColor", android.graphics.Color.parseColor(value)).apply();
                    Toast.makeText(this, "تم", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "اكتب # وبعدها 6 خانات", Toast.LENGTH_SHORT).show();
                }
            });
            button("استيراد خط (TTF أو OTF)", () -> {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("*/*");
                startActivityForResult(pick, 3);
            });
            note("شكل الأزرار");
            Spinner shapes = new Spinner(this);
            shapes.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Prefs.SHAPES));
            shapes.setSelection(p.getInt("shape", 0));
            shapes.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                    p.edit().putInt("shape", pos).apply();
                }
                @Override public void onNothingSelected(AdapterView<?> a) { }
            });
            box.addView(shapes);
            toggle("إضاءة RGB متحركة", "rgb", true);
            slider("سرعة الإضاءة", "speed", 0, 100, 40);
            slider("ارتفاع الأزرار", "height", 40, 64, 50);
            slider("استدارة الأزرار", "radius", 0, 22, 10);

            title("الكتابة");
            toggle("صف الأرقام", "numbers", true);
            toggle("اهتزاز", "vibrate", true);
            toggle("صوت المفاتيح", "sound", true);
            note("نوع الصوت");
            choose(Sounds.NAMES, "soundType", p.getInt("soundType", 0), null);
            slider("مستوى الصوت", "volume", 0, 100, 70);
            toggle("قائمة الأدوات فوق الكيبورد", "tools", true);
            field("الزر السريع بجانب المسافة", "quick", "،");

            title("العمل بدون إنترنت");
            note("نزّل لغتي الترجمة مرة واحدة والإنترنت يعمل، ثم تعمل الترجمة بدونه.");
            button("تنزيل لغتي الترجمة", () -> {
                String from = p.getString("from", "ar"), to = p.getString("to", "en");
                if (from.equals(to)) return;
                Toast.makeText(this, "جاري التنزيل…", Toast.LENGTH_SHORT).show();
                Translate.run("a", from, to, result -> Toast.makeText(this,
                        result != null ? "جاهزة بدون إنترنت" : "فشل التنزيل، تأكد من الإنترنت",
                        Toast.LENGTH_LONG).show());
            });
            toggle("الكتابة بالصوت بدون نت (تحتاج حزمة العربية)", "offlineVoice", false);
            title("الحافظة");
            toggle("حفظ النصوص المنسوخة", "history", true);
            button("مسح الحافظة", () -> {
                Clips.clear(this);
                Toast.makeText(this, "تم المسح", Toast.LENGTH_SHORT).show();
            });
            note("تظهر التغييرات عند فتح الكيبورد من جديد.");
        }

        @Override protected void onActivityResult(int request, int result, Intent data) {
            super.onActivityResult(request, result, data);
            if (result != RESULT_OK || data == null) return;
            if (request == 2) {
                boolean ok = data.getData() != null && saveBackground(data.getData());
                Toast.makeText(this, ok ? "تم وضع الخلفية" : "تعذر فتح الصورة", Toast.LENGTH_SHORT).show();
                return;
            }
            if (request == 3) {
                if (data.getData() != null && saveFont(data.getData())) {
                    p.edit().putInt("font", Prefs.FAMILIES.length).apply();
                    recreate();
                } else {
                    Toast.makeText(this, "هذا ليس ملف خط صالحاً", Toast.LENGTH_SHORT).show();
                }
                return;
            }
            if (request != 1) return;
            int added = 0;
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    if (save(data.getClipData().getItemAt(i).getUri(), i)) added++;
                }
            } else if (data.getData() != null && save(data.getData(), 0)) {
                added = 1;
            }
            Toast.makeText(this, "أضيف: " + added, Toast.LENGTH_SHORT).show();
        }

        private boolean saveBackground(Uri uri) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, o);
                }
                o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 1200);
                o.inJustDecodeBounds = false;
                Bitmap src;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    src = BitmapFactory.decodeStream(in, null, o);
                }
                if (src == null) return false;
                try (OutputStream os = new FileOutputStream(new File(getFilesDir(), "background.jpg"))) {
                    return src.compress(Bitmap.CompressFormat.JPEG, 90, os);
                }
            } catch (Exception e) {
                return false;
            }
        }

        private boolean saveFont(Uri uri) {
            File temp = new File(getFilesDir(), "font.tmp");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream os = new FileOutputStream(temp)) {
                byte[] buffer = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buffer)) > 0) {
                    total += n;
                    if (total > 20_000_000) return false;
                    os.write(buffer, 0, n);
                }
            } catch (Exception e) {
                return false;
            }
            // accept only TrueType / OpenType headers
            try (InputStream in = new java.io.FileInputStream(temp)) {
                int head = new java.io.DataInputStream(in).readInt();
                if (head != 0x00010000 && head != 0x4F54544F && head != 0x74727565) return false;
            } catch (Exception e) {
                return false;
            }
            return temp.renameTo(new File(getFilesDir(), "font.ttf"));
        }

        // fit the picture into a 512x512 transparent square
        private boolean save(Uri uri, int index) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, o);
                }
                o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 1024);
                o.inJustDecodeBounds = false;
                Bitmap src;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    src = BitmapFactory.decodeStream(in, null, o);
                }
                if (src == null) return false;
                float scale = 512f / Math.max(src.getWidth(), src.getHeight());
                float w = src.getWidth() * scale, h = src.getHeight() * scale;
                Bitmap out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
                new Canvas(out).drawBitmap(src, null,
                        new RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2), null);
                File file = new File(Stickers.dir(this), System.currentTimeMillis() + "-" + index + ".png");
                try (OutputStream os = new FileOutputStream(file)) {
                    return out.compress(Bitmap.CompressFormat.PNG, 100, os);
                }
            } catch (Exception e) {
                return false;
            }
        }

        // saves the picked position, or values[position] when values are given
        private void choose(String[] names, String key, int selected, int[] values) {
            Spinner spinner = new Spinner(this);
            spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
            spinner.setSelection(selected);
            spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                    // ignore the initial callback so a custom colour is not overwritten
                    if (pos == selected && !a.isPressed() && a.getTag() == null) return;
                    a.setTag(true);
                    p.edit().putInt(key, values == null ? pos : values[pos]).apply();
                }
                @Override public void onNothingSelected(AdapterView<?> a) { }
            });
            box.addView(spinner);
        }

        private static final int[] ACCENTS = {0xFF8D4A1F, 0xFFD9741E, 0xFF13408F, 0xFF0F7A5C, 0xFF8E2C6E, 0xFFB3362F};
        private int accent;

        private int nextColor() {
            return ACCENTS[accent++ % ACCENTS.length];
        }

        private android.graphics.drawable.GradientDrawable card(int color) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(36);
            return d;
        }

        // every design drawn in its own colours, two per row
        private void gallery() {
            float dp = getResources().getDisplayMetrics().density;
            LinearLayout row = null;
            for (int i = 0; i < Prefs.THEMES.length; i++) {
                if (i % 2 == 0) {
                    row = new LinearLayout(this);
                    box.addView(row);
                }
                final int pos = i;
                int[] th = Prefs.THEMES[i];
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding((int) (6 * dp), (int) (6 * dp), (int) (6 * dp), (int) (6 * dp));
                android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{th[0], th[5]});
                back.setCornerRadius(14 * dp);
                if (p.getInt("theme", 0) == i) back.setStroke((int) (4 * dp), 0xFFFF9800);
                tile.setBackground(back);
                for (String letters : new String[]{"ض ص ث ق ف", "ش س ي ب ل"}) {
                    LinearLayout keys = new LinearLayout(this);
                    keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    for (String letter : letters.split(" ")) {
                        TextView key = new TextView(this);
                        key.setText(letter);
                        key.setGravity(android.view.Gravity.CENTER);
                        key.setTextColor(th[3]);
                        android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
                        face.setColor(th[1]);
                        int shape = Prefs.THEME_SHAPE[i];
                        face.setCornerRadius((shape == 2 || shape == 3 ? 20 : shape == 1 ? 0 : 6) * dp);
                        int edge = Prefs.THEME_RGB[i]
                                ? android.graphics.Color.HSVToColor(new float[]{keys.getChildCount() * 70f, 0.8f, 1f}) : th[6];
                        if (edge != 0) face.setStroke(Math.max(1, (int) dp), edge);
                        key.setBackground(face);
                        LinearLayout.LayoutParams k = new LinearLayout.LayoutParams(0, (int) (28 * dp), 1);
                        k.setMargins((int) dp, (int) dp, (int) dp, (int) dp);
                        keys.addView(key, k);
                    }
                    tile.addView(keys);
                }
                TextView name = new TextView(this);
                name.setText((p.getInt("theme", 0) == i ? "✓ " : "") + Prefs.THEME_NAMES[i]);
                name.setGravity(android.view.Gravity.CENTER);
                name.setTextColor(th[3]);
                tile.addView(name);
                tile.setOnClickListener(v -> {
                    p.edit().putInt("theme", pos)
                            .putBoolean("rgb", Prefs.THEME_RGB[pos])
                            .putInt("shape", Prefs.THEME_SHAPE[pos])
                            .putInt("radius", Prefs.THEME_RADIUS[pos])
                            .commit();
                    // reopen at the same scroll position so the other controls show the new values
                    Intent again = getIntent().putExtra("scroll", page.getScrollY());
                    setIntent(again);
                    recreate();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                lp.setMargins((int) (4 * dp), (int) (4 * dp), (int) (4 * dp), (int) (4 * dp));
                row.addView(tile, lp);
            }
            if (Prefs.THEMES.length % 2 != 0) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }

        private void title(String s) {
            TextView t = note(s);
            t.setTextSize(20);
            t.setTextColor(0xFFFFFFFF);
            t.setPadding(32, 20, 32, 20);
            t.setBackground(card(nextColor()));
            ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(0, 40, 0, 20);
        }

        private TextView note(String s) {
            TextView t = new TextView(this);
            t.setText(s);
            box.addView(t);
            return t;
        }

        private void button(String s, Runnable action) {
            Button b = new Button(this);
            b.setText(s);
            b.setAllCaps(false);
            b.setTextColor(0xFFFFFFFF);
            b.setBackground(card(nextColor()));
            b.setOnClickListener(v -> action.run());
            box.addView(b);
            ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(0, 10, 0, 10);
        }

        private void toggle(String label, String key, boolean def) {
            Switch s = new Switch(this);
            s.setText(label);
            s.setChecked(p.getBoolean(key, def));
            s.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean(key, on).commit());
            s.setPadding(0, 20, 0, 20);
            box.addView(s);
        }

        private void slider(String label, String key, int min, int max, int def) {
            note(label);
            SeekBar s = new SeekBar(this);
            s.setMax(max - min);
            s.setProgress(p.getInt(key, def) - min);
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                    if (user) p.edit().putInt(key, v + min).apply();
                }
                @Override public void onStartTrackingTouch(SeekBar b) { }
                @Override public void onStopTrackingTouch(SeekBar b) { }
            });
            box.addView(s);
        }

        private void field(String hint, String key, String def) {
            EditText e = new EditText(this);
            e.setHint(hint);
            if (key != null) {
                e.setText(p.getString(key, def));
                e.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void afterTextChanged(Editable s) {
                        p.edit().putString(key, s.toString()).apply();
                    }
                });
            }
            box.addView(e);
        }
    }

    /** Key sounds synthesized on the phone: mechanical switch, soft, bubble. */
    static final class Sounds {
        static final String[] NAMES = {"ميكانيكي", "هادئ", "فقاعة"};
        private static final int RATE = 44100;
        private final SoundPool pool;
        private final int[] ids = new int[NAMES.length];

        Sounds(Context c) {
            pool = new SoundPool.Builder().setMaxStreams(6)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .build();
            for (int kind = 0; kind < ids.length; kind++) {
                File f = new File(c.getCacheDir(), "key" + kind + ".wav");
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(wav(kind));
                    ids[kind] = pool.load(f.getPath(), 1);
                } catch (IOException ignored) {
                }
            }
        }

        void play(int kind, int volume, boolean big) {
            if (kind < 0 || kind >= ids.length) kind = 0;
            float v = volume / 100f;
            pool.play(ids[kind], v, v, 1, 0, big ? 0.75f : 0.96f + (float) Math.random() * 0.08f);
        }

        void release() {
            pool.release();
        }

        private static byte[] wav(int kind) {
            int n = RATE * (kind == 0 ? 60 : 45) / 1000;
            ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
            b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16)
                    .putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2)
                    .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
            Random random = new Random(7);
            double low = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) RATE, v;
                double noise = random.nextDouble() * 2 - 1;
                low += 0.25 * (noise - low);
                if (kind == 0) {
                    // sharp click followed by the deeper "thock" of the key bottoming out
                    v = 0.7 * noise * Math.exp(-t * 900) + 0.5 * low * Math.exp(-t * 110)
                            + 0.35 * Math.sin(2 * Math.PI * 190 * t) * Math.exp(-t * 80);
                } else if (kind == 1) {
                    v = 0.8 * low * Math.exp(-t * 180);
                } else {
                    v = 0.6 * Math.sin(2 * Math.PI * (420 + 9000 * t) * t) * Math.exp(-t * 90);
                }
                b.putShort((short) (Math.max(-1, Math.min(1, v)) * 32000));
            }
            return b.array();
        }
    }

    /** Read-only access to the sticker being sent (cache/out only). */
    public static class StickerProvider extends ContentProvider {
        private File file(Uri uri) {
            String name = uri.getLastPathSegment();
            if (name == null || !name.matches("sticker-\\d+\\.(png|webp)")) return null;
            return new File(new File(getContext().getCacheDir(), "out"), name);
        }

        @Override public boolean onCreate() { return true; }

        @Override public String getType(Uri uri) {
            return uri.toString().endsWith(".webp") ? "image/webp" : "image/png";
        }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            File f = file(uri);
            if (f == null || !"r".equals(mode)) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override public Cursor query(Uri uri, String[] proj, String s, String[] a, String o) {
            File f = file(uri);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            if (f != null) c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        }

        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }

    /** Built-in stickers are drawn by code; user stickers are PNG files. */
    static final class Stickers {
        static final String[] TABS = {"تحيات", "حب", "مناسبات", "دعاء", "ردود", "مزاج", "عراقي", "دراسة", "صوري"};
        private static final String[][] ITEMS = {
            {"👋|السلام عليكم", "🤝|وعليكم السلام", "☀️|صباح الخير", "🌙|مساء الخير", "😴|تصبح على خير", "🌸|صباح الورد",
             "😊|هلا والله", "🚗|في الطريق", "✨|شلونك؟", "👋|مع السلامة", "🌹|أهلاً وسهلاً", "☕|قهوة الصباح", "🌞|يوم سعيد", "🌼|صباحك ورد", "🌌|ليلة سعيدة", "🤗|اشلونكم", "🫡|حياك الله", "🛫|رحلة موفقة", "🏠|وصلت البيت", "📞|اتصل بيه", "🕐|وينك؟", "🎈|منورين", "💐|نورتنا", "😄|أسعد الله أوقاتكم"},
            {"❤️|أحبك", "🥰|اشتقت لك", "🌹|يا غالي", "💐|لعيونك", "💖|أنت بالقلب", "🤗|حضن كبير",
             "😘|بوسة", "💞|الله يخليك لي", "🌷|يا ورد", "👩‍❤️‍👨|عمري", "💘|روحي", "🫶|فدوة أروحلك", "🌙|يا قمر", "🦋|يا حلو", "💌|رسالة حب", "🔐|قلبي إلك", "🌻|يا غالية", "🥺|لا تزعل", "💓|نبض قلبي", "🤍|دمت لي", "🎁|هديتك"},
            {"🎉|كل عام وأنتم بخير", "🌙|رمضان كريم", "🕌|عيد مبارك", "🎂|عيد ميلاد سعيد", "🎓|مبروك النجاح", "💍|ألف مبروك",
             "🎆|سنة سعيدة 2027", "👶|مبروك المولود", "🕋|حج مبرور", "🌙|رمضان مبارك", "🍽️|فطور شهي", "🕌|عيد أضحى مبارك", "🎄|أعياد مجيدة", "🌷|عيد الأم", "👔|عيد الأب", "🍎|عيد المعلم", "🌱|نوروز مبارك", "🏠|بيت العافية", "🚗|مبروك السيارة", "💼|مبروك الوظيفة", "🤲|تقبل الله"},
            {"🤲|الحمد لله", "✨|ما شاء الله", "🤲|جزاك الله خيراً", "🕌|جمعة مباركة", "🌿|الله يشفيك", "🤍|الله يرحمه",
             "📿|سبحان الله", "🤲|آمين", "🌟|بالتوفيق", "🕋|الله أكبر", "🌿|لا إله إلا الله", "📿|أستغفر الله", "🤲|اللهم صل على محمد", "🤍|إنا لله وإنا إليه راجعون", "🌧️|الله يرزقك", "🛡️|في حفظ الله", "💚|توكلت على الله", "🕊️|الله يفرجها", "🌸|الله يسعدك", "☝️|إن شاء الله", "✨|يا رب"},
            {"👍|تمام", "✅|صار", "🙏|شكراً", "😌|على راسي", "🤔|خليني أفكر", "😅|آسف",
             "👌|ممتاز", "🚫|لا أبداً", "⏳|دقيقة وأرجع", "😮|معقولة؟", "💪|كفو", "👏|أحسنت", "😉|ولا يهمك", "🤷|ما أدري", "🙄|بلا زحمة", "🫂|أنا وياك", "✋|لحظة", "📵|مشغول هسه", "😇|من عيوني", "🤞|إن شاء الله", "👀|دا أشوف", "🔥|خرافي", "💯|مية بالمية", "🤙|خابرني"},
            {"😂|متت ضحك", "😭|ليش هيچ", "😎|ولا يهمك", "🥱|نعسان", "🍔|جوعان", "😡|معصب",
             "🥳|فرحان", "🤯|راسي انفجر", "🫠|حر موت", "🥶|برد موت", "🤒|مريض", "😤|ملّيت", "🤤|أريد أكل", "🫣|مستحي", "😏|هاا؟", "🥲|ماشي الحال", "😬|ورطة", "🤩|روعة", "💤|أريد أنام", "🎮|خلي نلعب", "📱|طفى الشحن"},
            {"😎|هلا بالذيب", "🫡|تدلل", "❤️|عيوني انت", "🍵|جاي مهيل", "🐟|مسگوف", "🍢|كباب عراقي",
             "🤝|صار وتدلل", "😂|هاي شلون سالفة", "🌴|نخلة العراق", "🦁|أسد الرافدين", "🙌|عاشت ايدك", "😅|على كيفك",
             "🤔|شكو ماكو؟", "👌|خوش", "💪|سبع", "🫶|فدوة", "😴|دوخة", "🚶|دا أجي"},
            {"📚|دا أقرا", "✏️|امتحان باچر", "🎓|ناجح", "💻|دا أشتغل", "☕|استراحة", "📅|عندي موعد",
             "✅|خلصت الواجب", "😵|مخي وگف", "🤓|شاطر", "⏰|تأخرت", "📝|دز الملزمة", "🏆|الأول"},
        };
        private static final int[][] COLORS = {
            {0xFFFF6A88, 0xFFFF99AC}, {0xFF4776E6, 0xFF8E54E9}, {0xFF11998E, 0xFF38EF7D},
            {0xFFF7971E, 0xFFFFD200}, {0xFF0F2027, 0xFF2C7DA0}, {0xFFEE0979, 0xFFFF6A00},
        };

        static File dir(Context c) {
            File d = new File(c.getFilesDir(), "stickers");
            d.mkdirs();
            return d;
        }

        /** Ids: "tab:index" for built-in, "f:name" for user files. */
        static List<String> list(Context c, int tab) {
            List<String> out = new ArrayList<>();
            if (tab < ITEMS.length) {
                for (int i = 0; i < ITEMS[tab].length; i++) out.add(tab + ":" + i);
            } else {
                String[] names = dir(c).list();
                if (names != null) {
                    Arrays.sort(names);
                    for (String n : names) out.add("f:" + n);
                }
            }
            return out;
        }

        static Bitmap render(Context c, String id, int size) {
            if (id.startsWith("f:")) {
                Bitmap b = BitmapFactory.decodeFile(new File(dir(c), id.substring(2)).getPath());
                return b == null ? null : Bitmap.createScaledBitmap(b, size, size, true);
            }
            String[] parts = id.split(":");
            int tab = Integer.parseInt(parts[0]), i = Integer.parseInt(parts[1]);
            String[] item = ITEMS[tab][i].split("\\|");

            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.scale(size / 512f, size / 512f);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int[] col = COLORS[(tab + i) % COLORS.length];
            Path shape = shape((tab + i) % 3);
            p.setShader(new LinearGradient(0, 0, 512, 512, col[0], col[1], Shader.TileMode.CLAMP));
            p.setShadowLayer(14, 0, 8, 0x55000000);
            cv.drawPath(shape, p);
            p.clearShadowLayer();
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(16);
            p.setColor(0xFFFFFFFF);
            cv.drawPath(shape, p);

            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(170);
            cv.drawText(item[0], 256, 250, p);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(64);
            float w = p.measureText(item[1]);
            if (w > 370) p.setTextSize(64 * 370 / w);
            p.setShadowLayer(8, 0, 3, 0xAA000000);
            cv.drawText(item[1], 256, 370, p);
            return b;
        }

        private static Path shape(int kind) {
            Path path = new Path();
            if (kind == 0) {
                path.addCircle(256, 256, 236, Path.Direction.CW);
            } else if (kind == 1) {
                path.addRoundRect(new RectF(28, 40, 484, 472), 110, 110, Path.Direction.CW);
            } else {
                for (int i = 0; i < 32; i++) {
                    double a = Math.PI * i / 16;
                    float r = i % 2 == 0 ? 244 : 222;
                    float x = 256 + r * (float) Math.cos(a), y = 256 + r * (float) Math.sin(a);
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
            }
            return path;
        }
    }

    /** On-device translation: the text stays on the phone, only language models are downloaded. */
    static final class Translate {
        interface Done {
            void done(String result); // null on failure
        }

        static List<String> languages() {
            List<String> list = new ArrayList<>(TranslateLanguage.getAllLanguages());
            list.sort((a, b) -> name(a).compareTo(name(b)));
            return list;
        }

        static String name(String code) {
            return new Locale(code).getDisplayLanguage(new Locale("ar"));
        }

        // one client is reused, so live translation does not reload the model on every letter
        private static Translator client;
        private static String pair = "";

        static void run(String text, String from, String to, Done done) {
            if (!pair.equals(from + ">" + to)) {
                if (client != null) client.close();
                client = Translation.getClient(new TranslatorOptions.Builder()
                        .setSourceLanguage(from).setTargetLanguage(to).build());
                pair = from + ">" + to;
            }
            final Translator t = client;
            t.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                    .addOnSuccessListener(v -> t.translate(text)
                            .addOnSuccessListener(done::done)
                            .addOnFailureListener(e -> done.done(null)))
                    .addOnFailureListener(e -> done.done(null));
        }
    }

    /** AES-256-GCM with a key that never leaves the Android Keystore. */
    static final class Vault {
        private static final String ALIAS = "miftah.data";

        private static SecretKey key() throws Exception {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (!store.containsAlias(ALIAS)) {
                KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                g.init(new KeyGenParameterSpec.Builder(ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build());
                g.generateKey();
            }
            return (SecretKey) store.getKey(ALIAS, null);
        }

        /** Returns null on failure, so plain text is never written instead. */
        static String seal(String text) {
            try {
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, key());
                byte[] data = c.doFinal(text.getBytes("UTF-8"));
                return Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":"
                        + Base64.encodeToString(data, Base64.NO_WRAP);
            } catch (Exception e) {
                return null;
            }
        }

        static String open(String sealed) {
            try {
                String[] parts = sealed.split(":");
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
                return new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), "UTF-8");
            } catch (Exception e) {
                return null;
            }
        }
    }
}
