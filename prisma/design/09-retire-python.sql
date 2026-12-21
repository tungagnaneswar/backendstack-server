-- Run in one transaction after 08-library. Keep progress, sections and quiz attempts.
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
DO $$
DECLARE
  target uuid;
BEGIN
  INSERT INTO public._migrations(filename) VALUES ('backendstack-09-retire-python')
    ON CONFLICT (filename) DO NOTHING;
  IF NOT FOUND THEN RETURN; END IF;

  SELECT c.id INTO target FROM public.courses c
    JOIN public.course_catalog cc ON cc.course_id = c.id
    WHERE cc.slug = 'python' AND c.title = 'Python Development'
    FOR UPDATE OF c, cc;
  IF target IS NULL THEN RETURN; END IF;

  UPDATE public.lessons SET deleted_at = now(), updated_at = now(), is_published = false
    WHERE course_id = target AND deleted_at IS NULL;
  UPDATE public.quizzes SET deleted_at = now(), updated_at = now(), is_published = false
    WHERE course_id = target AND deleted_at IS NULL;
  UPDATE public.courses SET deleted_at = now(), updated_at = now(), is_published = false
    WHERE id = target AND deleted_at IS NULL;
END $$;
