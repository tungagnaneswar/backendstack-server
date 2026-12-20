const { scopedPrisma } = require('../../config/session.cjs');

class ProfileRepository {
  async findByUserId(userId) {
    return scopedPrisma(tx => tx.user_profile.findUnique({
      where: { user_id: userId },
      include: {
        users: {
          select: {
            name: true,
            email: true,
            role: true
          }
        }
      }
    }));
  }

  async upsertProfile(userId, profileData) {
    const { firstName, lastName, phone, bio, avatar_url, preferences, notifications } = profileData;
    
    let name;
    if (firstName !== undefined || lastName !== undefined) {
      name = [firstName, lastName].filter(Boolean).join(' ');
    }

    return scopedPrisma(tx => tx.user_profile.upsert({
      where: { user_id: userId },
      update: {
        phone,
        bio,
        avatar_url,
        preferences: preferences ? JSON.parse(JSON.stringify(preferences)) : undefined,
        notifications: notifications ? JSON.parse(JSON.stringify(notifications)) : undefined,
        updated_at: new Date(),
        ...(name && { users: { update: { name } } })
      },
      create: {
        user_id: userId,
        phone,
        bio,
        avatar_url,
        preferences: preferences ? JSON.parse(JSON.stringify(preferences)) : undefined,
        notifications: notifications ? JSON.parse(JSON.stringify(notifications)) : undefined
      },
      include: {
        users: {
          select: {
            name: true,
            email: true,
            role: true
          }
        }
      }
    }));
  }
}

module.exports = new ProfileRepository();
