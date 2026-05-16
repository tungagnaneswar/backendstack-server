const logger = require('../utils/logger.cjs');
const {
    S3_BUCKET_NAME,
    S3Client,
    PutObjectCommand,
    GetObjectCommand,
    DeleteObjectCommand
} = require('../../utils/awsConfig.cjs');

const uploadFile = async (file) => {
    try {
        if (!file) {
            throw new Error('No file uploaded.');
        }

        const fileName = Date.now() + '-' + file.originalname;
        const fileKey = `courses/${fileName}`;

        const params = {
            Bucket: S3_BUCKET_NAME,
            Key: fileKey,
            Body: file.buffer,
            ContentType: file.mimetype,
        };

        const command = new PutObjectCommand(params);
        await S3Client.send(command);

        const fileUrl = `https://${S3_BUCKET_NAME}.s3.${process.env.AWS_REGION}.amazonaws.com/${fileKey}`;

        return { fileUrl };
    } catch (error) {
        throw error;
    }
};

const getFileUrl = async (fileKey) => {
    try {
        const params = {
            Bucket: S3_BUCKET_NAME,
            Key: fileKey,
        };

        const command = new GetObjectCommand(params);
        const { Body } = await S3Client.send(command);

        const fileUrl = `https://${S3_BUCKET_NAME}.s3.${process.env.AWS_REGION}.amazonaws.com/${fileKey}`;
        return { fileUrl };
    } catch (error) {
        throw error;
    }
};

const deleteFile = async (fileKey) => {
    try {
        const params = {
            Bucket: S3_BUCKET_NAME,
            Key: fileKey,
        };

        const command = new DeleteObjectCommand(params);
        await S3Client.send(command);

        return { success: true };
    } catch (error) {
        throw error;
    }
};

module.exports = {
    uploadFile,
    getFileUrl,
    deleteFile
};