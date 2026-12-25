# Free Automatic Sync Setup (Supabase Free Tier — ₹0 / $0)

Supabase is 100% open-source (PostgreSQL). Its free tier gives you automatic two-way registration requests, Admin approval, and real-time policy/notice/Q&A sync with **zero credit card required**.

## 1. Create a Free Supabase Project (2 minutes)
1. Go to https://supabase.com → **Start your project** (free plan).
2. Create a new project (e.g. `localmind-dept`).
3. Open **SQL Editor** → paste the contents of `schema.sql` → click **Run**.
4. Open **Project Settings → API** and copy:
   - **Project URL** (e.g. `https://xyzcompany.supabase.co`)
   - **anon public key** (used in User app)
   - **service_role secret key** (optional — keep **ONLY** inside your private `LocalMindAdmin` app, never in the User app!).

## 2. Connect Both Apps
1. **LocalMindAdmin.apk (Your Phone Only):**
   - Open **Sync** tab → **Auto-Sync Server (Supabase)** → enter **Project URL** and **API Key** → tap **Save & Sync Now**.
   - Incoming registrations appear automatically under **Users → Pending**.
   - Tap **Approve**, **Disable**, **Deny Access**, or **Delete** — changes push automatically to all User phones!
2. **LocalMind.apk (User Phones):**
   - On the **Sign In / Create Account** screen → **Cloud Sync** → enter **Project URL** and **anon public key** once → tap **Save Server**.
   - When a user taps **Create Account**, the request is **automatically sent to Admin** and shows **Waiting for Admin Approval**.
   - As soon as Admin taps **Approve**, the User app **automatically unlocks** and pulls notices, verified Q&As, and policies!
   - If Admin taps **Deny Access**, the account is blocked immediately and cannot re-register with the same username/email.

> **Security Tip:** Before shipping to students, restrict `UPDATE`/`DELETE` policies on `localmind_users`, `localmind_notices`, `localmind_verified_qa`, and `localmind_policy` to `service_role` in Supabase SQL Editor and use your `service_role` key strictly inside `LocalMindAdmin.apk`.
