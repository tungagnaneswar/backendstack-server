'use strict';
const { scopedPrisma } = require('../../config/session.cjs');

const prisma = require('../../config/prisma.cjs');

// ── Queries ──────────────────────────────────────────────────────────────────

const getCourses = async () => {
  const courses = await prisma.courses.findMany({
    where: { is_published: true },
    orderBy: {
      created_at: 'desc',
    },
  });
  return courses;
};

const getCourseById = async (id) => {
  const course = await prisma.courses.findUnique({
    where: { id, is_published: true },
  });
  return course;
};

const createCourse = async (courseData) => {
  const { title, description, price, thumbnail_url, duration_hours, level } = courseData;
  const course = await scopedPrisma(tx => tx.courses.create({
    data: {
      title,
      description,
      price: price ?? 0,
      thumbnail_url,
      duration_hours,
      level: level ?? 'beginner',
    },
  }));
  return course;
};

const updateCourse = async (id, courseData) => {
  const allowed = ['title', 'description', 'price', 'thumbnail_url', 'duration_hours', 'level', 'is_published'];
  const data = {};
  for (const key of allowed) {
    if (courseData[key] !== undefined) {
      data[key] = courseData[key];
    }
  }

  if (Object.keys(data).length === 0) throw new Error('No valid fields to update.');
  
  data.updated_at = new Date();

  const course = await scopedPrisma(tx => tx.courses.update({
    where: { id, deleted_at: null },
    data,
  }));
  return course;
};

const deleteCourse = async (id) => {
  const course = await scopedPrisma(tx => tx.courses.update({
    where: { id, deleted_at: null },
    data: { deleted_at: new Date(), is_published: false, updated_at: new Date() },
  }));
  return course;
};

module.exports = {
  getCourses,
  getCourseById,
  createCourse,
  updateCourse,
  deleteCourse,
};