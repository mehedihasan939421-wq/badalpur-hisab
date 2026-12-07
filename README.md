# বদলপুর হিসাব — Android

বদলপুর কান্দাপাড়া সমাজসেবক সংগঠনের মাসভিত্তিক হিসাব রাখার Native Android অ্যাপ।

## প্রযুক্তি
- Kotlin + XML
- Android Gradle Plugin 8.7.3, Kotlin 2.0.21
- Android SDK 35, minimum SDK 26
- SharedPreferences-এ ডিভাইসের ভেতরে প্রাথমিক তথ্য সংরক্ষণ
- Android PdfDocument দিয়ে PDF এবং FileProvider দিয়ে PDF শেয়ার

## Export format
- PNG ledger body rows and total use the bundled Kalpurush font at a larger size; long values stay on one line and are fitted within each cell. The Kalpurush font and its SIL Open Font License are included under `app/src/main/assets/fonts/`.
- হিসাবের সম্পূর্ণ তালিকা একটি লম্বা PNG ছবিতে ডাউনলোড ও শেয়ার করা যায়; PDF export সরানো হয়েছে।
- PNG টেবিলের লেখা প্রতিটি ঘরে এক লাইনে মাঝখানে থাকে; প্রয়োজন হলে ফন্ট ছোট/সংকুচিত হয়, স্বয়ংক্রিয় লাইন-ব্রেক হয় না।

## এই প্রাথমিক সংস্করণে
- মাস ও সন নির্বাচন; PDF-এ সনের শেষে “ইং”
- তারিখ, নাম, টাকার পরিমাণ ও বিকাশের শেষ ৪ সংখ্যার ডিফল্ট কলাম
- নতুন কলাম ও সারি যোগ করা
- কলামের শিরোনাম এবং প্রতিটি ঘরের তথ্য সম্পাদনা
- নির্বাচিত মাস/সনের জন্য আলাদা লোকাল সেভ
- PDF ডাউনলোড ও শেয়ার
- PDF-এ চারদিকে ৯ মিমি মার্জিন
- পৃষ্ঠা পূর্ণ হলে পরের পৃষ্ঠায় টেবিলের সারি চালিয়ে যাওয়া
- টাকার পরিমাণ/টাকা নামে কলাম থাকলে PDF-এ সর্বমোট হিসাব

## Build

GitHub Actions workflow: `.github/workflows/android-build.yml`. If a run reports `startup_failure` with no jobs, the runner did not start; this is distinct from a Kotlin/Gradle compile failure. Retry from the Actions page after GitHub-hosted runner availability returns.

Android Studio-তে repository খুলে Gradle Sync করুন এবং app রান করুন।

## গুরুত্বপূর্ণ সীমাবদ্ধতা
এটি প্রথম foundation সংস্করণ, production release নয়। বাংলা PDF glyph rendering, বড় টেবিলের বাস্তব ডিভাইসে layout, বহু মাসের তথ্য দ্রুত নির্বাচন/লোড, backup/restore, UI test এবং clean build যাচাই বাকি। তথ্য বর্তমানে শুধু এই Android ডিভাইসের SharedPreferences-এ থাকে; cloud sync বা একাধিক ডিভাইসের মধ্যে ভাগাভাগি নেই। Android 10-এর আগের সংস্করণে PDF অ্যাপের Documents ফোল্ডারে রাখা হবে।
