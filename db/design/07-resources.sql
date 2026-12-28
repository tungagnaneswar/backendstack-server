-- Run after 05-access, in the migration owner's transaction.
ALTER TABLE public.resources ENABLE ROW LEVEL SECURITY;
CREATE POLICY published ON public.resources FOR SELECT TO backendstack_app
  USING (is_published OR (SELECT bs.can('content')));
CREATE POLICY resource_create ON public.resources FOR INSERT TO backendstack_app
  WITH CHECK ((SELECT bs.can('content')));
CREATE POLICY resource_edit ON public.resources FOR UPDATE TO backendstack_app
  USING ((SELECT bs.can('content'))) WITH CHECK ((SELECT bs.can('content')));
GRANT INSERT ON public.resources TO backendstack_app;
GRANT UPDATE (title, url, category, description, tags, pricing, position, is_published, updated_at)
  ON public.resources TO backendstack_app;
CREATE TRIGGER audit_resources AFTER INSERT OR UPDATE ON public.resources
  FOR EACH ROW EXECUTE FUNCTION bs.audit_write();
