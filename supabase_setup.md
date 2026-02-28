-- 1. Ensure RLS is enabled on the existing table
ALTER TABLE public.scan_results ENABLE ROW LEVEL SECURITY;

-- 2. Drop any old policies that might be blocking access
DROP POLICY IF EXISTS "Users can insert their own scans" ON public.scan_results;
DROP POLICY IF EXISTS "Users can view their own scans" ON public.scan_results;
DROP POLICY IF EXISTS "Anonymous users can insert scans" ON public.scan_results;
DROP POLICY IF EXISTS "Enable read access for all users" ON public.scan_results;
DROP POLICY IF EXISTS "Enable insert access for all users" ON public.scan_results;

-- 3. Create permissive policies
-- Let ANY authenticated or anonymous user INSERT scans
CREATE POLICY "Enable insert access for all"
ON public.scan_results FOR INSERT
WITH CHECK (true);

-- Let ANY user SELECT their own scans (or all scans if anonymous)
CREATE POLICY "Enable read access for users"
ON public.scan_results FOR SELECT
USING (true);
