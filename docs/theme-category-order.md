# ترتیب الفبایی دسته‌های تم / Theme category alphabetical order

دسته‌های تم در انتخاب‌گر تم بر اساس الفبای زبان رابط کاربری مرتب می‌شوند
(فارسی در رابط فارسی، انگلیسی در رابط انگلیسی). این سند الگوریتم دقیق را
مشخص می‌کند تا نسخه‌ی ویندوز (WPF) هم بتواند عیناً همان ترتیب را پیاده
کند. پیاده‌سازی مرجع در اندروید:
`android/core/domain/src/main/java/com/novelfa/reader/domain/CategoryOrder.kt`
(منطق خالص، بدون وابستگی به اندروید یا Collator سیستم‌عامل).

Theme categories in the theme picker sort alphabetically in the UI
language. This document is the exact spec so the Windows (WPF) app can
produce the identical order. Reference implementation (pure logic, no
Android/OS collator): `CategoryOrder.kt` above.

## الگوریتم / Algorithm

1. هر حرف برچسب دسته به یک رتبه (عدد) تبدیل می‌شود؛ رتبه‌ی کمتر زودتر
   می‌آید. مقایسه حرف‌به‌حرف روی دنباله‌ی رتبه‌هاست؛ دنباله‌ی کوتاه‌ترِ
   پیشوند، زودتر می‌آید.
2. خط اصلی زبان رابط اول می‌آید (حروف فارسی در رابط فارسی، لاتین در
   رابط انگلیسی)، بعد خط دیگر، بعد رقم‌ها به ترتیب مقدار، و در پایان
   هر حرف دیگر به ترتیب کد یونیکد.
3. فاصله، نشانه‌گذاری، نیم‌فاصله (ZWNJ) و اعراب نادیده گرفته می‌شوند؛
   پس «برده‌ی سایه» و `Re:Zero` فقط با حروفشان مقایسه می‌شوند.
4. صورت‌های دیگر حروف قبل از رتبه‌بندی به حرف پایه برمی‌گردند:
   آ/أ/إ/ٱ ← ا، ؤ ← و، ئ/ي/ى ← ی، ك ← ک، ة/ۀ ← ه.
5. حروف انگلیسی بدون حساسیت به بزرگی/کوچکی مقایسه می‌شوند.
6. تساوی کامل با ترتیب کد یونیکد برچسب اصلی شکسته می‌شود تا نتیجه
   هیچ‌وقت به ترتیب ورودی وابسته نباشد.

## جدول ترتیب حروف / Letter order tables

فارسی (۳۲ حرف، به همین ترتیب):

```
ا ب پ ت ث ج چ ح خ د ذ ر ز ژ س ش ص ض ط ظ ع غ ف ق ک گ ل م ن و ه ی
```

English (26 letters): `abcdefghijklmnopqrstuvwxyz`

## نتیجه برای دسته‌های فعلی / Current categories

- رابط فارسی: برده‌ی سایه ← ری:زیرو ← سایر ← مونوگاتاری
- English UI: Monogatari → Other → Re:Zero → Shadow Slave

تم‌های داخل هر دسته ترتیب تعریف‌شده‌ی خودشان را نگه می‌دارند؛ فقط
ترتیب خود دسته‌ها الفبایی است.

## اسکچ C# برای WPF / C# sketch for WPF

```csharp
using System;
using System.Collections.Generic;
using System.Linq;

public static class CategoryOrder
{
    public const string FaOrder = "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی";
    public const string EnOrder = "abcdefghijklmnopqrstuvwxyz";

    private static readonly Dictionary<char, char> Fold = new()
    {
        ['آ'] = 'ا', ['أ'] = 'ا', ['إ'] = 'ا', ['ٱ'] = 'ا',
        ['ؤ'] = 'و',
        ['ئ'] = 'ی', ['ي'] = 'ی', ['ى'] = 'ی',
        ['ك'] = 'ک',
        ['ة'] = 'ه', ['ۀ'] = 'ه',
    };

    // Rank of one character; -1 = ignored (space, punctuation,
    // ZWNJ, combining marks). Primary script first, then the
    // other script, then digits by value, then code point.
    private static int Rank(char c, bool english)
    {
        char f = Fold.TryGetValue(c, out var folded) ? folded : c;
        int fa = FaOrder.IndexOf(f);
        if (fa >= 0) return english ? EnOrder.Length + fa : fa;
        int en = EnOrder.IndexOf(char.ToLowerInvariant(f));
        if (en >= 0) return english ? en : FaOrder.Length + en;
        if (char.IsDigit(f))
        {
            int value = f is >= '0' and <= '9' ? f - '0'
                : f is >= '۰' and <= '۹' ? f - '۰'
                : f is >= '٠' and <= '٩' ? f - '٠' : 0;
            return FaOrder.Length + EnOrder.Length + value;
        }
        if (char.IsLetter(f))
            return FaOrder.Length + EnOrder.Length + 10 + f;
        return -1;
    }

    private static List<int> Key(string label, bool english) =>
        label.Select(c => Rank(c, english)).Where(r => r >= 0).ToList();

    public static int Compare(string a, string b, bool english)
    {
        if (a == b) return 0;
        var ka = Key(a, english);
        var kb = Key(b, english);
        int n = Math.Min(ka.Count, kb.Count);
        for (int i = 0; i < n; i++)
            if (ka[i] != kb[i]) return ka[i] - kb[i];
        if (ka.Count != kb.Count) return ka.Count - kb.Count;
        return string.CompareOrdinal(a, b); // deterministic tie-break
    }
}

// Usage: categories.OrderBy(c => c.Label,
//     Comparer<string>.Create((a, b) =>
//         CategoryOrder.Compare(a, b, english: uiIsEnglish)));
```
