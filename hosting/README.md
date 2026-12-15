# Kotha Caption — Hosting Guide (হোস্টিং করার গাইড)

এই ফোল্ডারে আপনার **Kotha Caption** ওয়েবসাইটের সম্পূর্ণ হোস্টিং-রেডি ভার্সন রয়েছে। একই Google অ্যাকাউন্ট দিয়ে লগইন করে WhatsApp/imo-এর লাইভ কল, রেকর্ডিং, ক্যাপশন এবং পিকচার দেখতে ও শুনতে নিচের যেকোনো একটি পদ্ধতিতে হোস্ট করুন:

## ১. Firebase Hosting (সবচেয়ে সহজ ও ফ্রি)
প্রজেক্ট রুট ফোল্ডার থেকে নিচের ২টি কমান্ড চালান:
```bash
firebase login
firebase deploy --only hosting
```
ডিপ্লয় শেষ হলে আপনার ওয়েবসাইট চালু হবে:
- `https://rubel-bank-4e09d.web.app`

*(গুরুত্বপূর্ণ: আপনার ডোমেইনটি Firebase Console → Authentication → Settings → Authorized domains-এ যুক্ত থাকলে Google Sign-In সাথে সাথে কাজ করবে; `rubel-bank-4e09d.web.app` ও `localhost` ডিফল্টভাবেই অনুমোদিত থাকে।)*

## ২. Vercel / Netlify / cPanel / GitHub Pages (Static Hosting)
- **Vercel-এ ডিপ্লয় করলে:** প্রজেক্ট রুটে `vercel.json` যুক্ত আছে (যা স্বয়ংক্রিয়ভাবে `hosting/` ফোল্ডার সার্ভ করে), অথবা Vercel Dashboard → **Settings → Build and Deployment → Root Directory**-তে `hosting` সেট করে **Redeploy** দিন।
- **অন্যান্য স্ট্যাটিক হোস্টিং:** শুধু `hosting/index.html` ফাইলটি আপনার হোস্টিংয়ের `public_html` বা ডিপ্লয় ফোল্ডারে আপলোড করুন।
- **গুরুত্বপূর্ণ (Google Sign-In-এর জন্য):** Vercel বা কাস্টম ডোমেইন (যেমন `kotha-caption.vercel.app`) ব্যবহার করলে সেই ডোমেইনটি **Firebase Console → Authentication → Settings → Authorized domains**-এ অবশ্যই যুক্ত করে দিন।

## ৩. Node.js Server / Render / Railway / VPS (কাস্টম Webhook সহ)
আপনি যদি অ্যাপের `Settings → ওয়েবসাইট Webhook URL`-এ নিজস্ব সার্ভার লিংক দিতে চান:
```bash
cd hosting
npm start
```
- ওয়েব পোর্টাল: `https://your-domain.com/`
- Webhook POST URL: `https://your-domain.com/api/call-recordings`
