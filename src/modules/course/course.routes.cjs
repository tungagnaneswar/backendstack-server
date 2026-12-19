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

const { requireAdmin } = require('../../middlewares/admin.middleware.cjs');

router.get('/', getCourses);
router.get('/:id', getCourseById);
router.post('/', authenticateToken, requireAdmin, createCourse);
router.put('/:id', authenticateToken, requireAdmin, updateCourse);
router.delete('/:id', authenticateToken, requireAdmin, deleteCourse);

module.exports = router;