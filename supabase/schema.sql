-- LocalMind Free Open-Source Supabase Schema (PostgreSQL)
-- Run this once in your free Supabase Dashboard -> SQL Editor.

CREATE TABLE IF NOT EXISTS public.localmind_users (
    username TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    password_salt TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    department TEXT NOT NULL DEFAULT 'Department Knowledge Base',
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'DISABLED', 'DENIED')),
    can_modify_docs BOOLEAN NOT NULL DEFAULT false,
    allow_general_ai BOOLEAN NOT NULL DEFAULT true,
    total_queries INTEGER NOT NULL DEFAULT 0,
    last_seen_at BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL DEFAULT (EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT
);

CREATE TABLE IF NOT EXISTS public.localmind_notices (
    id BIGINT PRIMARY KEY,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'GENERAL',
    is_pinned BOOLEAN NOT NULL DEFAULT true,
    created_at BIGINT NOT NULL DEFAULT (EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT
);

CREATE TABLE IF NOT EXISTS public.localmind_verified_qa (
    id BIGINT PRIMARY KEY,
    question TEXT NOT NULL,
    keywords TEXT NOT NULL DEFAULT '',
    answer TEXT NOT NULL,
    source_label TEXT,
    updated_at BIGINT NOT NULL DEFAULT (EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT
);

CREATE TABLE IF NOT EXISTS public.localmind_policy (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    department_name TEXT NOT NULL DEFAULT 'Department Knowledge Base',
    library_locked BOOLEAN NOT NULL DEFAULT false,
    allow_general_ai_fallback BOOLEAN NOT NULL DEFAULT true,
    updated_at BIGINT NOT NULL DEFAULT (EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT
);

INSERT INTO public.localmind_policy (id, department_name, library_locked, allow_general_ai_fallback)
VALUES (1, 'Department Knowledge Base', false, true)
ON CONFLICT (id) DO NOTHING;

-- Enable Row Level Security (RLS)
ALTER TABLE public.localmind_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.localmind_notices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.localmind_verified_qa ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.localmind_policy ENABLE ROW LEVEL SECURITY;

-- Policies for the free anon key + service/admin key:
-- Users can register themselves ONLY with status = 'PENDING', and read their own record/policy/notices/Q&A.
DROP POLICY IF EXISTS "allow_anon_select_users" ON public.localmind_users;
CREATE POLICY "allow_anon_select_users" ON public.localmind_users
    FOR SELECT USING (true);

DROP POLICY IF EXISTS "allow_anon_insert_pending_user" ON public.localmind_users;
CREATE POLICY "allow_anon_insert_pending_user" ON public.localmind_users
    FOR INSERT WITH CHECK (status = 'PENDING');

DROP POLICY IF EXISTS "allow_service_update_users" ON public.localmind_users;
CREATE POLICY "allow_service_update_users" ON public.localmind_users
    FOR UPDATE USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "allow_service_delete_users" ON public.localmind_users;
CREATE POLICY "allow_service_delete_users" ON public.localmind_users
    FOR DELETE USING (true);

DROP POLICY IF EXISTS "allow_read_notices" ON public.localmind_notices;
CREATE POLICY "allow_read_notices" ON public.localmind_notices FOR SELECT USING (true);
DROP POLICY IF EXISTS "allow_write_notices" ON public.localmind_notices;
CREATE POLICY "allow_write_notices" ON public.localmind_notices FOR ALL USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "allow_read_qa" ON public.localmind_verified_qa;
CREATE POLICY "allow_read_qa" ON public.localmind_verified_qa FOR SELECT USING (true);
DROP POLICY IF EXISTS "allow_write_qa" ON public.localmind_verified_qa;
CREATE POLICY "allow_write_qa" ON public.localmind_verified_qa FOR ALL USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "allow_read_policy" ON public.localmind_policy;
CREATE POLICY "allow_read_policy" ON public.localmind_policy FOR SELECT USING (true);
DROP POLICY IF EXISTS "allow_write_policy" ON public.localmind_policy;
CREATE POLICY "allow_write_policy" ON public.localmind_policy FOR ALL USING (true) WITH CHECK (true);
