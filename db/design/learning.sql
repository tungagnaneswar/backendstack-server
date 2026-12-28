-- Run inside the curriculum installer transaction. Use the application
-- session for the actor. Do not accept a user ID or a score from the browser.
CREATE FUNCTION bs.submit_quiz(target uuid, choices integer[])
RETURNS TABLE("position" integer, correct integer, explanation text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  learner int := bs.actor();
  attempt uuid;
  question_count int;
BEGIN
  IF learner IS NULL THEN RAISE insufficient_privilege; END IF;
  SELECT count(*) INTO question_count FROM public.quiz_questions item
    JOIN public.quizzes q ON item.quiz_id=q.id
    LEFT JOIN public.courses c ON c.id=q.course_id
    WHERE q.id=target AND q.is_published AND (q.course_id IS NULL OR c.is_published);
  IF question_count=0 OR cardinality(choices) IS DISTINCT FROM question_count OR EXISTS (
    SELECT FROM public.quiz_questions item WHERE quiz_id=target
      AND (choices[item.position] IS NULL OR choices[item.position] < 0
        OR choices[item.position] >= cardinality(item.options))
  ) THEN RETURN; END IF;
  INSERT INTO public.quiz_attempts(user_id,quiz_id,submitted_at)
    VALUES (learner,target,now()) RETURNING id INTO attempt;
  INSERT INTO public.quiz_answers(attempt_id,quiz_id,position,selected_index)
    SELECT attempt,target,item.position,choices[item.position]
    FROM public.quiz_questions item WHERE item.quiz_id=target;
  RETURN QUERY SELECT item.position,item.correct_index,item.explanation
    FROM public.quiz_questions item WHERE item.quiz_id=target ORDER BY item.position;
END $$;
REVOKE EXECUTE ON FUNCTION bs.submit_quiz(uuid,integer[]) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.submit_quiz(uuid,integer[]) TO backendstack_app;

-- Store at most one start per account, lesson and UTC date. No URLs, IPs,
-- device IDs, source code or new tracking cookie. Anonymous reads stay public.
CREATE TABLE public.lesson_visits (
  user_id integer NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  lesson_id uuid NOT NULL REFERENCES public.lessons(id) ON DELETE CASCADE,
  day date NOT NULL DEFAULT ((now() AT TIME ZONE 'UTC')::date),
  PRIMARY KEY (user_id,lesson_id,day)
);
CREATE INDEX lesson_visits_day_idx ON public.lesson_visits(day);
ALTER TABLE public.lesson_visits ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_visits ON public.lesson_visits TO backendstack_app
  USING (user_id=(SELECT bs.actor())) WITH CHECK (user_id=(SELECT bs.actor()));
GRANT INSERT(user_id,lesson_id) ON public.lesson_visits TO backendstack_app;

CREATE FUNCTION bs.learning_report()
RETURNS TABLE("Metric" text, "Total" bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE since_date date := (now() AT TIME ZONE 'UTC')::date - 27;
BEGIN
  IF NOT bs.can('analytics') THEN RAISE insufficient_privilege; END IF;
  RETURN QUERY WITH visits AS (
    SELECT user_id,lesson_id,count(DISTINCT day) days FROM public.lesson_visits
    WHERE day>=since_date GROUP BY user_id,lesson_id
  )
  SELECT 'Signed-in readers',count(DISTINCT user_id) FROM visits
  UNION ALL SELECT 'Readers on multiple days',count(*) FROM (
    SELECT user_id FROM public.lesson_visits WHERE day>=since_date GROUP BY user_id HAVING count(DISTINCT day)>1
  ) returning_readers
  UNION ALL SELECT 'Distinct learner and lesson pairs',count(*) FROM visits
  UNION ALL SELECT 'Visited lessons marked complete',count(*) FROM visits
    JOIN public.lesson_completions USING (lesson_id,user_id)
  UNION ALL SELECT 'Practice submissions',count(*) FROM public.practice_attempts
    WHERE created_at >= since_date::timestamp AT TIME ZONE 'UTC' AND mode='submit'
  UNION ALL SELECT 'Quiz submissions',count(*) FROM public.quiz_attempts
    WHERE submitted_at >= since_date::timestamp AT TIME ZONE 'UTC'
  UNION ALL SELECT 'Lesson feedback messages',count(*) FROM public.support_feedback
    WHERE created_at >= since_date::timestamp AT TIME ZONE 'UTC' AND category='lesson';
END $$;
CREATE FUNCTION bs.lesson_report()
RETURNS TABLE("Course" text,"Lesson" text,"Readers" bigint,"Completed" bigint,"Still open" bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  IF NOT bs.can('analytics') THEN RAISE insufficient_privilege; END IF;
  RETURN QUERY WITH visits AS (
    SELECT DISTINCT user_id,lesson_id FROM public.lesson_visits
      WHERE day >= (now() AT TIME ZONE 'UTC')::date - 27
  )
  SELECT c.title,l.title,count(*),count(done.user_id),count(*)-count(done.user_id)
    FROM visits v JOIN public.lessons l ON l.id=v.lesson_id JOIN public.courses c ON c.id=l.course_id
    LEFT JOIN public.lesson_completions done ON done.lesson_id=v.lesson_id AND done.user_id=v.user_id
    GROUP BY c.title,l.id ORDER BY 5 DESC,3 DESC,2;
END $$;
REVOKE EXECUTE ON FUNCTION bs.learning_report(),bs.lesson_report() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.learning_report(),bs.lesson_report() TO backendstack_app;
