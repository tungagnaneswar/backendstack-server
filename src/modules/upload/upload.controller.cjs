const logger = require('../utils/logger.cjs');

const uploadFile = async (req, res) => {
    try {
        const file = req.file;
        if (!file) {
            throw new Error('No file uploaded.');
        }
        const { url } = await uploadFile(file);
        res.json({ url });
    } catch (error) {
        logger.error('Error uploading file', error);
        res.status(500).json({ message: 'Error uploading file' });
    }
};

module.exports = {
    uploadFile,
};