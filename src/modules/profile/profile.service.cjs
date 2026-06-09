const profileRepository = require('./profile.repository.cjs');

class ProfileService {
  async getProfile(userId) {
    let profile = await profileRepository.findByUserId(userId);
    
    // If the profile doesn't exist yet, we can return a default structure 
    // or we could throw an error. Returning an empty shell is usually better for UI.
    if (!profile) {
      return null;
    }
    
    return this._formatProfile(profile);
  }

  async updateProfile(userId, profileData) {
    const updatedProfile = await profileRepository.upsertProfile(userId, profileData);
    return this._formatProfile(updatedProfile);
  }

  _formatProfile(profile) {
    // Flatten users object if exists
    const { users, ...rest } = profile;
    
    // Split name to firstName and lastName for frontend
    let firstName = '';
    let lastName = '';
    if (users?.name) {
      const parts = users.name.split(' ');
      firstName = parts[0] || '';
      lastName = parts.slice(1).join(' ') || '';
    }

    return {
      ...rest,
      firstName,
      lastName,
      email: users?.email,
      role: users?.role,
    };
  }
}

module.exports = new ProfileService();
