<div align="center">

<img src="docs/images/hero_banner.jpg" alt="Kotha Caption — WhatsApp & imo Live Call Recorder, AI Captioner & Cloud Portal" width="100%" />

# 🎙️ Kotha Caption (কথা ক্যাপশন)

**WhatsApp ও imo কলের অটো রেকর্ডিং, লাইভ বাংলা/ইংরেজি AI ক্যাপশন, রিয়েল-টাইম লাইভ শ্রবণ, পিকচার সিঙ্ক এবং হোস্টেড ওয়েব পোর্টাল**

[![Android](https://img.shields.io/badge/Platform-Android%20(Kotlin%20%2B%20Compose)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#)
[![Firebase](https://img.shields.io/badge/Backend-Firebase%20Firestore%20%26%20Auth-FFCA28?style=for-the-badge&logo=firebase&logoColor=black)](#)
[![Gemini AI](https://img.shields.io/badge/AI-Firebase%20AI%20Logic%20(Gemini)-4285F4?style=for-the-badge&logo=google&logoColor=white)](#)
[![Hosting](https://img.shields.io/badge/Web%20Portal-Ready%20to%20Host-0D9488?style=for-the-badge&logo=googlechrome&logoColor=white)](#)

</div>

---

## ✨ মূল বৈশিষ্ট্যসমূহ (Key Features)

| বৈশিষ্ট্য | বিবরণ |
| :--- | :--- |
| 📞 **অটো WhatsApp ও imo কল রেকর্ডিং** | `NotificationListenerService`-এর মাধ্যমে কল শুরু হওয়া মাত্র স্বয়ংক্রিয়ভাবে রেকর্ডিং শুরু ও কল শেষে বন্ধ হয়। |
| 🎧 **রিয়েল-টাইম লাইভ কল শ্রবণ (LIVE NOW)** | কথা বলার সময় প্রতি ৪ সেকেন্ডে লাইভ অডিও স্ট্রিম হয়—অন্য ফোন বা ওয়েবসাইট থেকে চলমান সময়সহ সরাসরি শোনা যায়। |
| 🤖 **Gemini AI বাংলা ও ইংরেজি ক্যাপশন** | কথোপকথন বিশ্লেষণ করে স্পিকার অনুযায়ী (Speaker 1 / Speaker 2) টাইমস্ট্যাম্পসহ বাংলা/ইংরেজি ক্যাপশন ও সারসংক্ষেপ তৈরি করে। |
| 📡 **অফলাইন কিউ + অটো ক্লাউড সিঙ্ক** | ইন্টারনেট না থাকলে ফোনে নিরাপদে সেভ থাকে; অনলাইন সংযোগ পেলেই WorkManager-এর মাধ্যমে অটোমেটিক অ্যাকাউন্ট ও ওয়েবসাইটে পৌঁছে যায়। |
| 🖼️ **পিকচার শেয়ার ও গ্যালারি সিঙ্ক** | ফোনের Photo Picker বা WhatsApp/imo থেকে ছবি শেয়ার করলেই সরাসরি ওয়েব পোর্টাল ও ক্লাউড গ্যালারিতে দেখা যায়। |
| 🛡️ **২৪/৭ ব্যাকগ্রাউন্ড সচল ব্যবস্থা** | অ্যাপ বন্ধ করে বা ফোন রিস্টার্ট করে চালু করলেও `AlwaysOnGuardService` ও বুট রিসিভারের মাধ্যমে সচল থাকে। |
| 🌐 **এক অ্যাকাউন্টে মোবাইল + ওয়েবসাইট** | একই Google অ্যাকাউন্টে সাইন-ইন করে মোবাইল অ্যাপ এবং হোস্টেড ওয়েব ড্যাশবোর্ড—দুই জায়গা থেকেই সব দেখা ও শোনা যায়। |

---

## 🎙️ লাইভ স্টুডিও ও AI ক্যাপশন (Live Studio & AI Transcription)

<p align="center">
  <img src="docs/images/live_studio.jpg" alt="Kotha Caption Live Call Recording and AI Diarized Captions" width="92%" />
</p>

- **Mic + Speaker & Mic + System Audio**: সাধারণ মাইক্রোফোন অথবা Android `AudioPlaybackCapture` ব্যবহার করে পরিষ্কার কল অডিও ধারণ।
- **ভাসমান ক্যাপশন (Picture-in-Picture)**: WhatsApp বা imo স্ক্রিনে থাকা অবস্থাতেই ছোট ভাসমান উইন্ডোতে লাইভ ক্যাপশন ও টাইমার প্রদর্শন।
- **SRT সাবটাইটেল ও টেক্সট এক্সপোর্ট**: যেকোনো রেকর্ডিংয়ের ক্যাপশন `.srt` সাবটাইটেল বা প্লেইন টেক্সট হিসেবে শেয়ার ও সংরক্ষণ।

---

## 🌐 হোস্টেড ওয়েবসাইট পোর্টাল ও লাইভ মনিটর (Hosted Web Portal)

<p align="center">
  <img src="docs/images/web_portal.jpg" alt="Kotha Caption Cloud Web Portal Live Stream and Photo Gallery" width="92%" />
</p>

প্রজেক্টের [`hosting/`](hosting/) ফোল্ডারে সম্পূর্ণ রেডি-টু-হোস্ট ওয়েব ড্যাশবোর্ড দেওয়া আছে:

1. **সরাসরি লাইভ শুনুন (Live Audio Monitor)**: Web Audio API ব্যবহার করে কল চলাকালীন বর্তমান সময় পর্যন্ত লাইভ অডিও ও ক্যাপশন শোনার সুবিধা।
2. **কল রেকর্ডিং প্লেয়ার**: ক্লাউড থেকে অডিও চাঙ্ক জোড়া লাগিয়ে ব্রাউজারেই প্লে, `.wav` এবং `.srt` ডাউনলোড।
3. **পিকচার গ্যালারি**: শেয়ার করা সব ছবি ফুল-স্ক্রিন লাইটবক্স প্রিভিউসহ দেখার সুবিধা।
4. **অপশনাল Webhook সার্ভার**: নিজস্ব Node.js সার্ভার, Render, Railway বা VPS-এ চালানোর জন্য `hosting/server.mjs` যুক্ত আছে।

---

## 🚀 দ্রুত সেটআপ ও হোস্টিং নির্দেশিকা (Setup & Deployment)

### ১. Android অ্যাপ রান ও বিল্ড
```bash
./gradlew assembleDebug
```
> **নোট:** Firebase ও Google Sign-In প্রজেক্ট (`google-services.json`) এবং Firestore Security Rules (`firestore.rules`) প্রজেক্টে যুক্ত করা আছে।

### ২. ওয়েবসাইট হোস্টিং (Firebase Hosting)
প্রজেক্ট রুট ডিরেক্টরি থেকে নিচের কমান্ড ২টি চালান:
```bash
firebase login
firebase deploy --only hosting
```
ডিপ্লয় সম্পন্ন হলে আপনার ওয়েব পোর্টাল চালু হবে:
- **Web Portal URL:** `https://rubel-bank-4e09d.web.app`

### ৩. Node.js / VPS / Render-এ Webhook সহ হোস্টিং
```bash
cd hosting
npm start
```
- **ওয়েবসাইট:** `https://your-domain.com/`
- **অ্যাপের Settings → ওয়েবসাইট Webhook URL:** `https://your-domain.com/api/call-recordings`

*(বিস্তারিত হোস্টিং গাইড দেখুন: [`hosting/README.md`](hosting/README.md))*

---

### ৪. GitHub থেকে অটো APK রিলিজ (GitHub Releases)
প্রজেক্টে `.github/workflows/release-apk.yml` যুক্ত করা আছে—ফলে কোড GitHub-এ পুশ করলেই অটো APK তৈরি হয়ে রিলিজ পেজে পাওয়া যাবে:

1. **প্রয়োজনীয় GitHub Secrets যোগ করুন (প্রথমবার):**
   - রিপোজিটরির **Settings → Secrets and variables → Actions → New repository secret**-এ নিচের ২টি সিক্রেট যোগ করুন:
     - `GOOGLE_SERVICES_JSON`: `app/google-services.json` ফাইলের সম্পূর্ণ কনটেন্ট
     - `DEBUG_KEYSTORE_BASE64`: `debug.keystore.base64` ফাইলের সম্পূর্ণ কনটেন্ট *(এটি ছাড়া Google Sign-In-এর SHA-1 মিলবে না)*
2. **১-ক্লিকে রিলিজ তৈরি (GitHub UI থেকে):**
   - আপনার GitHub রিপোজিটরির **Actions → Release Android APK → Run workflow** বাটনে ক্লিক করুন।
   - কিছুক্ষণের মধ্যেই **Releases** সেকশনে ডাউনলোডযোগ্য `.apk` ফাইল প্রকাশ হয়ে যাবে।
3. **Git Tag পুশ করে রিলিজ:**
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
4. *(ঐচ্ছিক) Play Store-এর জন্য নিজস্ব Release Keystore ব্যবহার করতে চাইলে `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD` যোগ করলে পাশাপাশি Signed Release `.apk` এবং `.aab`-ও রিলিজ হবে।*

---

## 📱 ব্যবহারের নিয়ম (Quick User Guide)

1. অ্যাপে আপনার **Google অ্যাকাউন্ট** দিয়ে সাইন-ইন করুন।
2. **Settings** থেকে **Notification Access** এবং **Battery Unrestricted** অনুমতি চালু করুন—যাতে অ্যাপ বন্ধ থাকলেও ২৪/৭ কাজ করে।
3. WhatsApp বা imo-তে কল করলে অটো রেকর্ডিং ও লাইভ স্ট্রিমিং শুরু হবে।
4. অন্য ফোন বা ব্রাউজার থেকে একই Google অ্যাকাউন্টে ঢুকে **Account Sync → "সরাসরি লাইভ শুনুন"** চাপলেই লাইভ কথা ও সময় শুনতে পারবেন।

---

<div align="center">
  <sub>Built with Kotlin, Jetpack Compose, Material 3, Room, WorkManager, Firebase Auth/Firestore & Gemini AI</sub>
</div>
