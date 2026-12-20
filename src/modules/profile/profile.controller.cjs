const profileService = require('./profile.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');

async function getProfile(req, res) {
  try {
    const userId = req.user.id;
    let profile = await profileService.getProfile(userId);
    
    // If not found, create a default empty profile
    if (!profile) {
       profile = await profileService.updateProfile(userId, {});
    }

    sendSuccess(res, profile);
  } catch (error) {
    sendError(res, 'Unable to access profile.', 500);
  }
}

async function updateProfile(req, res) {
  try {
    const userId = req.user.id;
    const profileData = req.body;
    
    const updatedProfile = await profileService.updateProfile(userId, profileData);
    
    sendSuccess(res, updatedProfile);
  } catch (error) {
    sendError(res, 'Unable to access profile.', 500);
  }
}

module.exports = {
  getProfile,
  updateProfile
};
