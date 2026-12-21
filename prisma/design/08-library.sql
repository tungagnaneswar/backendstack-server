-- Requires 05-access. Also upgrades installations that ran 07-resources.
ALTER TABLE public.users DROP CONSTRAINT allowed_permissions,
  ADD CONSTRAINT allowed_permissions CHECK (
    (role = 'admin' OR cardinality(permissions) = 0)
    AND permissions <@ ARRAY['content','courses','lessons','problems','articles','resources','jobs',
                             'interviews','quizzes','users','analytics','support','billing']
    AND array_position(permissions,NULL) IS NULL
  );

ALTER TABLE public.quizzes ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE public.interview_questions ADD COLUMN IF NOT EXISTS voice_points text[] NOT NULL DEFAULT '{}';
DROP POLICY IF EXISTS resource_delete ON public.resources;
DROP POLICY IF EXISTS resource_create ON public.resources;
DROP POLICY IF EXISTS resource_edit ON public.resources;
DROP POLICY IF EXISTS published ON public.resources;
DROP POLICY teach ON public.courses;
DROP POLICY published ON public.courses;
DROP TRIGGER IF EXISTS audit_resources ON public.resources;
DROP TRIGGER audit_courses ON public.courses;

CREATE FUNCTION bs.audit_content() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,pg_temp AS $$
DECLARE event text := lower(TG_OP);
BEGIN
  IF TG_OP='UPDATE' AND OLD.deleted_at IS DISTINCT FROM NEW.deleted_at THEN
    event := CASE WHEN NEW.deleted_at IS NULL THEN 'restore' ELSE 'trash' END;
  END IF;
  INSERT INTO public.admin_audit_log(actor_id,action,target_type,target_id)
    VALUES(bs.actor(),event,TG_TABLE_NAME,coalesce(to_jsonb(NEW)->>'id',to_jsonb(NEW)->>'slug'));
  RETURN NULL;
END $$;
REVOKE EXECUTE ON FUNCTION bs.audit_content() FROM PUBLIC;

DO $$
DECLARE
  item record;
  visible text;
BEGIN
  FOR item IN SELECT * FROM (VALUES
    ('courses','courses'),('lessons','lessons'),('practice_problems','problems'),
    ('articles','articles'),('resources','resources'),('jobs','jobs'),
    ('interview_questions','interviews'),('quizzes','quizzes'),
    ('course_catalog','courses'),('lesson_sections','lessons'),
    ('problem_versions','problems'),('practice_cases','problems'),('quiz_questions','quizzes')
  ) AS rules(tbl,capability) LOOP
    EXECUTE format('REVOKE DELETE, TRUNCATE ON public.%I FROM backendstack_app', item.tbl);
    EXECUTE format('GRANT INSERT, UPDATE ON public.%I TO backendstack_app', item.tbl);
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY',item.tbl);
    EXECUTE format('CREATE POLICY manage_content ON public.%I TO backendstack_app
      USING ((SELECT bs.can(''content'') OR bs.can(%L)))
      WITH CHECK ((SELECT bs.can(''content'') OR bs.can(%L)))',item.tbl,item.capability,item.capability);
    IF item.tbl IN ('course_catalog','lesson_sections','problem_versions','practice_cases','quiz_questions') THEN
      visible := CASE item.tbl
        WHEN 'course_catalog' THEN 'EXISTS (SELECT FROM public.courses c WHERE c.id=course_id)'
        WHEN 'lesson_sections' THEN 'EXISTS (SELECT FROM public.lessons l WHERE l.id=lesson_id)'
        WHEN 'problem_versions' THEN 'published_at <= now() AND EXISTS (SELECT FROM public.practice_problems p WHERE p.id=problem_id)'
        WHEN 'practice_cases' THEN 'EXISTS (SELECT FROM public.problem_versions v WHERE v.problem_id=practice_cases.problem_id AND v.revision=practice_cases.revision)'
        WHEN 'quiz_questions' THEN 'EXISTS (SELECT FROM public.quizzes q WHERE q.id=quiz_id)' END;
    ELSE
      EXECUTE format('ALTER TABLE public.%I ADD COLUMN deleted_at timestamptz',item.tbl);
      -- All existing public queries already require publication. Enforce this
      -- invariant even for old clients that try to publish an item in Trash.
      EXECUTE format('ALTER TABLE public.%I ADD CONSTRAINT trash_is_private CHECK (deleted_at IS NULL OR %s)',
        item.tbl, CASE WHEN item.tbl='articles' THEN 'published_at IS NULL' ELSE 'NOT is_published' END);
      EXECUTE format('CREATE TRIGGER audit_content AFTER INSERT OR UPDATE ON public.%I
        FOR EACH ROW EXECUTE FUNCTION bs.audit_content()',item.tbl);
      visible := CASE WHEN item.tbl='articles' THEN 'published_at <= now()' ELSE 'is_published' END;
    END IF;
    EXECUTE format('CREATE POLICY published ON public.%I FOR SELECT TO backendstack_app USING (%s)',item.tbl,visible);
  END LOOP;
END $$;

-- Lesson and quiz editors need course names for the parent selector, including
-- drafts. Avoid giving them access to unpublished course details.
CREATE FUNCTION bs.course_choices() RETURNS TABLE(value uuid,label text) LANGUAGE sql STABLE SECURITY DEFINER
SET search_path=pg_catalog,pg_temp AS $$
  SELECT id,title FROM public.courses WHERE deleted_at IS NULL AND
    (bs.can('content') OR bs.can('lessons') OR bs.can('quizzes')) ORDER BY title
$$;
REVOKE EXECUTE ON FUNCTION bs.course_choices() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.course_choices() TO backendstack_app;
