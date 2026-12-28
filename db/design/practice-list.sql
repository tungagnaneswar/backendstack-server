-- $1 is the user ID or NULL for guests. $2 is a track slug or NULL for all tracks.
-- Pick the latest public revision before applying any difficulty filter.
SELECT p.id, p.track_slug, p.company, p.company_url, p.topics, p.resource_url,
       v.revision, v.title, v.difficulty, v.kind, s.user_id IS NOT NULL AS solved
FROM practice_tracks t
JOIN practice_problems p ON p.track_slug = t.slug
JOIN LATERAL (
  SELECT revision, title, difficulty, kind
  FROM problem_versions
  WHERE problem_id = p.id AND published_at <= now()
  ORDER BY published_at DESC, revision DESC
  LIMIT 1
) v ON true
LEFT JOIN practice_solves s ON s.problem_id = p.id AND s.user_id = $1
WHERE p.is_published AND ($2::text IS NULL OR p.track_slug = $2)
ORDER BY t.position, p.position;
