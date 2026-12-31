-- Optional owner deployment after 015. Populate both columns offline using the same embedding model.
BEGIN;
CREATE EXTENSION IF NOT EXISTS vector;
ALTER TABLE knowledge_chunks ADD COLUMN IF NOT EXISTS embedding vector(1536);
ALTER TABLE question_rubrics ADD COLUMN IF NOT EXISTS embedding vector(1536);
CREATE OR REPLACE VIEW voice_similarity WITH (security_invoker=true) AS
 SELECT r.question_id,c.slug,c.embedding <=> r.embedding AS distance
 FROM question_rubrics r JOIN knowledge_chunks c USING(topic)
 WHERE r.embedding IS NOT NULL AND c.embedding IS NOT NULL;
GRANT SELECT ON voice_similarity TO backendstack_app;
COMMIT;
