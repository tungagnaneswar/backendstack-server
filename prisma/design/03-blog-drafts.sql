-- Legacy teaser cards have no body. Keep published_at null pending editorial review.
BEGIN;
SET LOCAL lock_timeout = '5s';
INSERT INTO public.articles
  (position, slug, title, excerpt, author, read_time, cover_theme, tags, sections, metadata)
VALUES
  (1, 'draft-why-modern-education-systems-need-an-ai-infrastructure-layer', 'Why Modern Education Systems Need an AI Infrastructure Layer', 'Millions of colleges globally still run on spreadsheets and legacy systems. Here''s our vision for changing that.', '{"name": "Gnaneswar", "role": "Founder"}', '8 min read', '', ARRAY['Vision'], '[]', '{"originalDate": "Apr 15, 2026", "featured": true}'),
  (2, 'draft-how-ai-resume-builders-are-changing-campus-careers', 'How AI Resume Builders Are Changing Campus Careers', 'Students at 50+ colleges are using AI to craft resumes that actually get shortlisted. Here''s what we''ve learned.', '{"name": "", "role": ""}', '5 min read', '', ARRAY['Product'], '[]', '{"originalDate": "Apr 10, 2026", "featured": false}'),
  (3, 'draft-the-complete-guide-to-automating-your-career-cell', 'The Complete Guide to Automating Your Career Cell', 'A step-by-step playbook for TPOs looking to digitize their entire career success workflow in under 2 weeks.', '{"name": "", "role": ""}', '12 min read', '', ARRAY['Guide'], '[]', '{"originalDate": "Apr 5, 2026", "featured": false}'),
  (4, 'draft-multi-language-support-reaching-500m-vernacular-users', 'Multi-Language Support: Reaching 500M+ Vernacular Users', 'Why we built native Hindi, Tamil, Telugu, and Kannada support — and what it means for EdTech accessibility.', '{"name": "", "role": ""}', '6 min read', '', ARRAY['Engineering'], '[]', '{"originalDate": "Mar 28, 2026", "featured": false}'),
  (5, 'draft-from-0-to-100-institutions-our-growth-playbook', 'From 0 to 100 Institutions: Our Growth Playbook', 'The strategies, mistakes, and breakthroughs from our first year of scaling BackendStack globally.', '{"name": "", "role": ""}', '10 min read', '', ARRAY['Growth'], '[]', '{"originalDate": "Mar 20, 2026", "featured": false}'),
  (6, 'draft-building-a-career-analytics-dashboard-that-tpos-actually-use', 'Building a Career Analytics Dashboard That TPOs Actually Use', 'We interviewed 30 career officers to understand what data matters. Here''s what we built.', '{"name": "", "role": ""}', '7 min read', '', ARRAY['Product'], '[]', '{"originalDate": "Mar 15, 2026", "featured": false}'),
  (7, 'draft-the-state-of-campus-hiring-globally-2026-report', 'The State of Campus Hiring Globally: 2026 Report', 'Key insights from analyzing 10,000+ career drives across 100+ institutions.', '{"name": "", "role": ""}', '15 min read', '', ARRAY['Research'], '[]', '{"originalDate": "Mar 8, 2026", "featured": false}')
ON CONFLICT (slug) DO NOTHING;
INSERT INTO public._migrations(filename) VALUES ('backendstack-03-blog-drafts') ON CONFLICT (filename) DO NOTHING;
COMMIT;
