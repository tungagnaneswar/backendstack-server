'use strict';

const logger = require('../../utils/logger.cjs');
const courseService = require('./course.service.cjs');

const UUID_RX = /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i;

function validThumbnail(value) {
  if (value === undefined || value === null || value === '') return true;
  if (typeof value !== 'string' || value.length > 1000) return false;
  return value.startsWith('/') || /^https:\/\//i.test(value);
}

function validateCoursePayload(body, requireTitle) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) return 'Invalid course payload.';
  const { title, description, price, thumbnail_url, duration_hours, level, is_published } = body;
  if (requireTitle && (typeof title !== 'string' || !title.trim())) return 'Course title is required.';
  if (title !== undefined && (typeof title !== 'string' || !title.trim() || title.length > 255)) return 'Invalid course title.';
  if (description !== undefined && description !== null && typeof description !== 'string') return 'Invalid course description.';
  if (price !== undefined && (typeof price !== 'number' || !Number.isFinite(price) || price < 0)) return 'Invalid course price.';
  if (duration_hours !== undefined && duration_hours !== null && (typeof duration_hours !== 'number' || !Number.isFinite(duration_hours) || duration_hours < 0)) {
    return 'Invalid course duration.';
  }
  if (level !== undefined && (typeof level !== 'string' || level.length > 50)) return 'Invalid course level.';
  if (is_published !== undefined && typeof is_published !== 'boolean') return 'Invalid publish flag.';
  if (!validThumbnail(thumbnail_url)) return 'Invalid thumbnail URL.';
  return null;
}

const getCourses = async (req, res) => {
  try {
    const courses = await courseService.getCourses();
    res.json(courses);
  } catch (error) {
    logger.error('Error fetching courses', error.code || error.name);
    res.status(500).json({ message: 'Error fetching courses' });
  }
};

const getCourseById = async (req, res) => {
  if (!UUID_RX.test(req.params.id || '')) return res.status(400).json({ message: 'Invalid course ID' });
  try {
    const course = await courseService.getCourseById(req.params.id);
    if (!course) return res.status(404).json({ message: 'Course not found' });
    res.json(course);
  } catch (error) {
    logger.error('Error fetching course', error.code || error.name);
    res.status(500).json({ message: 'Error fetching course' });
  }
};

const createCourse = async (req, res) => {
  const invalid = validateCoursePayload(req.body, true);
  if (invalid) return res.status(400).json({ message: invalid });
  try {
    const course = await courseService.createCourse(req.body);
    res.json(course);
  } catch (error) {
    logger.error('Error creating course', error.code || error.name);
    res.status(500).json({ message: 'Error creating course' });
  }
};

const updateCourse = async (req, res) => {
  if (!UUID_RX.test(req.params.id || '')) return res.status(400).json({ message: 'Invalid course ID' });
  const invalid = validateCoursePayload(req.body, false);
  if (invalid) return res.status(400).json({ message: invalid });
  try {
    const course = await courseService.updateCourse(req.params.id, req.body);
    res.json(course);
  } catch (error) {
    logger.error('Error updating course', error.code || error.name);
    res.status(500).json({ message: 'Error updating course' });
  }
};

const deleteCourse = async (req, res) => {
  if (!UUID_RX.test(req.params.id || '')) return res.status(400).json({ message: 'Invalid course ID' });
  try {
    const course = await courseService.deleteCourse(req.params.id);
    res.json(course);
  } catch (error) {
    logger.error('Error deleting course', error.code || error.name);
    res.status(500).json({ message: 'Error deleting course' });
  }
};

module.exports = {
  getCourses,
  getCourseById,
  createCourse,
  updateCourse,
  deleteCourse,
};
