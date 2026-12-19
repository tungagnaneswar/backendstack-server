const logger = require('../../utils/logger.cjs');
const courseService = require('./course.service.cjs');

const getCourses = async (req, res) => {
    try {
        const courses = await courseService.getCourses();
        res.json(courses);
    } catch (error) {
        logger.error('Error fetching courses', error);
        res.status(500).json({ message: 'Error fetching courses' });
    }
};

const getCourseById = async (req, res) => {
    try {
        const course = await courseService.getCourseById(req.params.id);
        if (!course) return res.status(404).json({ message: "Course not found" });
        res.json(course);
    } catch (error) {
        logger.error('Error fetching course', error);
        res.status(500).json({ message: 'Error fetching course' });
    }
};

const createCourse = async (req, res) => {
    try {
        const course = await courseService.createCourse(req.body);
        res.json(course);
    } catch (error) {
        logger.error('Error creating course', error);
        res.status(500).json({ message: 'Error creating course' });
    }
};

const updateCourse = async (req, res) => {
    try {
        const course = await courseService.updateCourse(req.params.id, req.body);
        res.json(course);
    } catch (error) {
        logger.error('Error updating course', error);
        res.status(500).json({ message: 'Error updating course' });
    }
};

const deleteCourse = async (req, res) => {
    try {
        const course = await courseService.deleteCourse(req.params.id);
        res.json(course);
    } catch (error) {
        logger.error('Error deleting course', error);
        res.status(500).json({ message: 'Error deleting course' });
    }
};

module.exports = {
    getCourses,
    getCourseById,
    createCourse,
    updateCourse,
    deleteCourse
};