package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.response.UserProfileResponse;
import com.smartkrishisahayak.entity.FarmerProfile;
import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.exception.ResourceNotFoundException;
import com.smartkrishisahayak.repository.UserRepository;
import com.smartkrishisahayak.security.UserPrincipal;
import com.smartkrishisahayak.service.AuthService;
import com.smartkrishisahayak.service.UserActivityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);

    private final UserRepository userRepository;
    private final UserActivityService userActivityService;

    @Autowired
    public AuthServiceImpl(UserRepository userRepository, UserActivityService userActivityService) {
        this.userRepository = userRepository;
        this.userActivityService = userActivityService;
    }

    @Override
    public void logout(UserPrincipal userPrincipal) {
        if (userPrincipal != null && userPrincipal.getId() != null) {
            try {
                userActivityService.recordLogout(userPrincipal.getId());
            } catch (Exception ex) {
                log.warn("Unable to record logout activity audit for user ID={}: {}",
                        userPrincipal.getId(), ex.getMessage());
            }
        }
        SecurityContextHolder.clearContext();
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile(UserPrincipal userPrincipal) {
        User user = userRepository.findById(userPrincipal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userPrincipal.getId()));

        UserProfileResponse response = new UserProfileResponse();
        response.setUserId(user.getId());
        response.setSupabaseAuthUserId(user.getSupabaseAuthUserId());
        response.setFullName(user.getFullName());
        response.setMobileNumber(user.getMobileNumber());
        response.setEmail(user.getEmail());
        response.setPreferredLanguage(user.getPreferredLanguage());
        response.setRole(user.getRole());
        response.setEnabled(user.isEnabled());
        response.setCreatedAt(user.getCreatedAt());

        if (user.getFarmerProfile() != null) {
            FarmerProfile profile = user.getFarmerProfile();
            response.setState(profile.getState());
            response.setDistrict(profile.getDistrict());
            response.setTaluka(profile.getTaluka());
            response.setVillage(profile.getVillage());
            response.setLandSizeAcres(profile.getLandSizeAcres());
            response.setPrimaryCrops(profile.getPrimaryCrops());
            response.setSoilType(profile.getSoilType());
        }

        return response;
    }
}
