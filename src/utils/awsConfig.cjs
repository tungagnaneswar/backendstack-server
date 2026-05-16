const multer = require('multer');
const { S3Client, GetObjectCommand, PutObjectCommand, DeleteObjectCommand } = require('@aws-sdk/client-s3');
const { getSignedUrl } = require('@aws-sdk/s3-request-presigner');

// AWS S3 Setup
const s3 = new S3Client({
  region: process.env.AWS_REGION,
  credentials: {
    accessKeyId: process.env.AWS_ACCESS_KEY_ID,
    secretAccessKey: process.env.AWS_SECRET_ACCESS_KEY,
  },
});

const S3_BUCKET_NAME = process.env.S3_BUCKET_NAME;

// Multer Setup for single image upload
const fileFilter = (req, file, cb) => {
  const allowedTypes = ['image/jpeg', 'image/png'];
  if (allowedTypes.includes(file.mimetype)) cb(null, true);
  else cb(new Error('Only .jpg, .jpeg, .png files are allowed!'));
};

const upload = multer({
  storage: multer.memoryStorage(),
  fileFilter,
  limits: { fileSize: 10 * 1024 * 1024 }, // 10 MB limit for images
});

/**
 * Upload a file to S3
 * @param {Buffer} fileBuffer - The file buffer
 * @param {string} key - The S3 key (path/filename)
 * @param {string} contentType - The MIME type of the file
 * @returns {Promise<{success: boolean, key?: string, error?: string}>}
 */
const uploadFile = async (fileBuffer, key, contentType) => {
  try {
    const command = new PutObjectCommand({
      Bucket: S3_BUCKET_NAME,
      Key: key,
      Body: fileBuffer,
      ContentType: contentType,
    });

    await s3.send(command);
    return { success: true, key };
  } catch (err) {
    console.error(`Failed to upload file to S3: ${err.message}`);
    return { success: false, error: err.message };
  }
};

/**
 * Delete a file from S3
 * @param {string} key - The S3 key (path/filename) to delete
 * @returns {Promise<{success: boolean, error?: string}>}
 */
const deleteFile = async (key) => {
  if (!key) return { success: false, error: 'No key provided' };
  try {
    const command = new DeleteObjectCommand({
      Bucket: S3_BUCKET_NAME,
      Key: key,
    });
    await s3.send(command);
    console.log(`Successfully deleted file from S3: ${key}`);
    return { success: true };
  } catch (err) {
    console.error(`Failed to delete file from S3: ${err.message}`);
    return { success: false, error: err.message };
  }
};

// Helper function to generate signed URL for a single S3 key
const generateSignedUrl = async (key) => {
  if (!key) return null;
  try {
    return await getSignedUrl(
      s3,
      new GetObjectCommand({ Bucket: S3_BUCKET_NAME, Key: key }),
      { expiresIn: 3600 } // 1 hour
    );
  } catch (err) {
    console.warn(`Failed to generate URL for key: ${key}. Error: ${err.message}`);
    return null;
  }
};

// Helper function to generate signed URLs from the S3 KEY OBJECT {uuid: key_path}
const generateSignedUrls = async (imageMap) => {
  // Check if imageMap is valid and has keys
  if (!imageMap || typeof imageMap !== 'object' || Object.keys(imageMap).length === 0) return {};

  const signedUrlMap = {};
  const keys = Object.values(imageMap); // Extract S3 key paths
  const uuids = Object.keys(imageMap); // Get the UUIDs

  const urls = await Promise.all(
    keys.map(async (key) => {
      try {
        return await getSignedUrl(
          s3,
          new GetObjectCommand({ Bucket: S3_BUCKET_NAME, Key: key }),
          { expiresIn: 3600 } // 1 hour
        );
      } catch (err) {
        console.warn(`Failed to generate URL for key: ${key}. Error: ${err.message}`);
        return null; // Skip if error
      }
    })
  );

  // Rebuild the map structure: {uuid: signed_url}
  urls.forEach((url, index) => {
    if (url) {
      signedUrlMap[uuids[index]] = url;
    }
  });

  return signedUrlMap;
};

// Multer error handler
const multerErrorHandler = (err, req, res, next) => {
    if (err instanceof multer.MulterError) {
      if (err.code === 'LIMIT_FILE_SIZE') {
        return res.status(400).json({ success: false, error: 'File size must be less than 10MB' });
      }
      return res.status(400).json({ success: false, error: `Upload error: ${err.message}` });
    } else if (err) {
      return res.status(400).json({ success: false, error: err.message });
    }
    next();
  };

module.exports = {
  upload,
  uploadFile,
  deleteFile,
  generateSignedUrl,
  generateSignedUrls,
  multerErrorHandler,
  fileFilter,
};
