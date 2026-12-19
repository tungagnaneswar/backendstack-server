-- $1 is the authenticated integer user ID. Includes published courses with no lessons.
SELECT c.id, cc.slug, c.title, count(l.id)::integer AS total,
       count(done.lesson_id)::integer AS completed,
       coalesce(sum(done.xp), 0)::integer AS xp,
       coalesce(round(100.0 * count(done.lesson_id) / nullif(count(l.id), 0)), 0)::integer AS percent,
       coalesce((array_agg(l.slug ORDER BY l.position) FILTER (WHERE done.lesson_id IS NULL))[1],
                (array_agg(l.slug ORDER BY l.position))[1]) AS next_lesson
FROM courses c
JOIN course_catalog cc ON cc.course_id = c.id
LEFT JOIN lessons l ON l.course_id = c.id AND l.is_published
LEFT JOIN lesson_completions done ON done.lesson_id = l.id AND done.user_id = $1
WHERE c.is_published
GROUP BY c.id, cc.course_id
ORDER BY cc.position, cc.slug;
