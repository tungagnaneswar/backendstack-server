const express = require('express');
const router = express.Router();
const {
    getCourses,
    getCourseById,
    createCourse,
    updateCourse,
    deleteCourse
} = require('./course.controller.cjs');
const authenticateToken = require('../../middlewares/auth.middleware.cjs');

const { requirePermission } = require('../../middlewares/admin.middleware.cjs');
const permitted = requirePermission('courses');

router.get('/', getCourses);
router.get('/:id', getCourseById);
router.post('/', authenticateToken, permitted, createCourse);
router.put('/:id', authenticateToken, permitted, updateCourse);
router.delete('/:id', authenticateToken, permitted, deleteCourse);

module.exports = router;