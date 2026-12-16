package com.smartkrishisahayak.dto.request;

import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Permitted profile fields synchronized from an authenticated Supabase Auth user.
 * Security note: userId, supabaseAuthUserId, role, and enabled flags are strictly
 * derived on the server from the verified JWT and PostgreSQL database—never from client input.
 */
public class SupabaseSyncRequest {

    @Size(min = 2, max = 100, message = "Full name must be between 2 and 100 characters")
    private String fullName;

    @Pattern(regexp = "^$|^[0-9]{10}$", message = "Mobile number must be exactly 10 digits")
    private String mobileNumber;

    private PreferredLanguage preferredLanguage;

    @Size(max = 50, message = "State must not exceed 50 characters")
    private String state;

    @Size(max = 50, message = "District must not exceed 50 characters")
    private String district;

    @Size(max = 50, message = "Taluka must not exceed 50 characters")
    private String taluka;

    @Size(max = 50, message = "Village must not exceed 50 characters")
    private String village;

    @DecimalMin(value = "0.0", inclusive = true, message = "Land size must be 0 or greater")
    private BigDecimal landSizeAcres;

    @Size(max = 255, message = "Primary crops must not exceed 255 characters")
    private String primaryCrops;

    @Size(max = 50, message = "Soil type must not exceed 50 characters")
    private String soilType;

    private Boolean recordLogin = Boolean.FALSE;

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getMobileNumber() {
        return mobileNumber;
    }

    public void setMobileNumber(String mobileNumber) {
        this.mobileNumber = mobileNumber;
    }

    public PreferredLanguage getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(PreferredLanguage preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }

    public String getTaluka() {
        return taluka;
    }

    public void setTaluka(String taluka) {
        this.taluka = taluka;
    }

    public String getVillage() {
        return village;
    }

    public void setVillage(String village) {
        this.village = village;
    }

    public BigDecimal getLandSizeAcres() {
        return landSizeAcres;
    }

    public void setLandSizeAcres(BigDecimal landSizeAcres) {
        this.landSizeAcres = landSizeAcres;
    }

    public String getPrimaryCrops() {
        return primaryCrops;
    }

    public void setPrimaryCrops(String primaryCrops) {
        this.primaryCrops = primaryCrops;
    }

    public String getSoilType() {
        return soilType;
    }

    public void setSoilType(String soilType) {
        this.soilType = soilType;
    }

    public Boolean getRecordLogin() {
        return recordLogin;
    }

    public void setRecordLogin(Boolean recordLogin) {
        this.recordLogin = recordLogin;
    }
}
