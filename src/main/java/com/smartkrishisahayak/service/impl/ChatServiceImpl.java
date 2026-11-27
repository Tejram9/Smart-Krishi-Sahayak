package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.request.ChatMessageRequest;
import com.smartkrishisahayak.dto.response.ChatMessageResponse;
import com.smartkrishisahayak.dto.response.ChatResponse;
import com.smartkrishisahayak.dto.response.ChatSessionResponse;
import com.smartkrishisahayak.dto.response.SafetyAssessment;
import com.smartkrishisahayak.entity.ChatMessage;
import com.smartkrishisahayak.entity.ChatSession;
import com.smartkrishisahayak.entity.FarmerProfile;
import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.MessageSender;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.exception.ResourceNotFoundException;
import com.smartkrishisahayak.repository.ChatMessageRepository;
import com.smartkrishisahayak.repository.ChatSessionRepository;
import com.smartkrishisahayak.repository.FarmerProfileRepository;
import com.smartkrishisahayak.repository.UserRepository;
import com.smartkrishisahayak.security.UserPrincipal;
import com.smartkrishisahayak.service.AgricultureKnowledgeService;
import com.smartkrishisahayak.service.AgricultureSafetyService;
import com.smartkrishisahayak.service.AiChatService;
import com.smartkrishisahayak.service.ChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ChatServiceImpl implements ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);
    private static final DateTimeFormatter SESSION_TITLE_FORMATTER =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm");

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final AiChatService aiChatService;
    private final AgricultureKnowledgeService agricultureKnowledgeService;
    private final AgricultureSafetyService agricultureSafetyService;

    @Autowired(required = false)
    private FarmerProfileRepository farmerProfileRepository;

    @Autowired
    public ChatServiceImpl(ChatSessionRepository chatSessionRepository,
                           ChatMessageRepository chatMessageRepository,
                           UserRepository userRepository,
                           AiChatService aiChatService,
                           AgricultureKnowledgeService agricultureKnowledgeService,
                           AgricultureSafetyService agricultureSafetyService) {
        this.chatSessionRepository = chatSessionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.aiChatService = aiChatService;
        this.agricultureKnowledgeService = agricultureKnowledgeService;
        this.agricultureSafetyService = agricultureSafetyService;
    }

    @Override
    @Transactional
    public ChatSessionResponse createSession(UserPrincipal principal) {
        log.debug("Creating new chat session for user ID={}", principal.getId());
        User user = resolveUser(principal);

        String title = "Chat Session - " + LocalDateTime.now().format(SESSION_TITLE_FORMATTER);
        PreferredLanguage language = user.getPreferredLanguage() != null
                ? user.getPreferredLanguage()
                : PreferredLanguage.EN;

        ChatSession session = new ChatSession(user, title, language);
        ChatSession saved = chatSessionRepository.save(session);
        log.info("Created chat session ID={} for user ID={}", saved.getId(), principal.getId());
        return mapToSessionResponse(saved);
    }

    private User resolveUser(UserPrincipal principal) {
        return userRepository.findById(principal.getId())
                .orElseGet(() -> {
                    String mobile = principal.getMobileNumber();
                    if (mobile != null && !mobile.trim().isEmpty()) {
                        java.util.Optional<User> byMobile = userRepository.findByMobileNumber(mobile.trim());
                        if (byMobile.isPresent()) {
                            return byMobile.get();
                        }
                    }
                    com.smartkrishisahayak.entity.enums.UserRole role = principal.getRole() != null ? principal.getRole() : com.smartkrishisahayak.entity.enums.UserRole.ROLE_FARMER;
                    String safeMobile = (mobile != null && !mobile.trim().isEmpty()) ? mobile.trim() : ("farmer_" + principal.getId());
                    String safeName = principal.getFullName() != null ? principal.getFullName() : "Farmer User";
                    PreferredLanguage lang = principal.getPreferredLanguage() != null ? principal.getPreferredLanguage() : PreferredLanguage.MR;

                    User u = new User(safeName, safeMobile, "$2a$10$wT8K5kX1b5s3vL2q2.2P8.wW2R0H4G8kQ6O4N2M0K8L6J4H2G0", lang, role);
                    if (principal.getEmail() != null) {
                        u.setEmail(principal.getEmail());
                    }
                    try {
                        return userRepository.save(u);
                    } catch (Exception e) {
                        return userRepository.findByMobileNumber(safeMobile).orElse(u);
                    }
                });
    }

    @Override
    @Transactional
    public ChatResponse sendMessage(Long sessionId, ChatMessageRequest request, UserPrincipal principal) {
        User user = resolveUser(principal);
        log.debug("User ID={} sending message (requested session ID={})", user.getId(), sessionId);

        ChatSession session;
        if (sessionId != null && sessionId > 0) {
            session = chatSessionRepository.findById(sessionId)
                    .orElseThrow(() -> new ResourceNotFoundException("ChatSession", "id", sessionId));

            boolean isOwner = session.getUser().getId().equals(user.getId())
                    || (user.getMobileNumber() != null && user.getMobileNumber().equals(session.getUser().getMobileNumber()));
            if (!isOwner) {
                log.warn("Access denied: user ID={} attempted to access session ID={} owned by user ID={}",
                        user.getId(), sessionId, session.getUser().getId());
                throw new AccessDeniedException("You do not have permission to access this chat session.");
            }
        } else {
            // Direct send: find user's latest session or auto-create a resilient session
            List<ChatSession> userSessions = chatSessionRepository.findByUserIdOrderByUpdatedAtDesc(user.getId());
            if (!userSessions.isEmpty()) {
                session = userSessions.get(0);
            } else {
                PreferredLanguage defaultLang = user.getPreferredLanguage() != null ? user.getPreferredLanguage() : PreferredLanguage.MR;
                String defaultTitle = "Chat Session - " + LocalDateTime.now().format(SESSION_TITLE_FORMATTER);
                session = new ChatSession(user, defaultTitle, defaultLang);
                session = chatSessionRepository.save(session);
                log.info("Auto-created resilient chat session ID={} for user ID={}", session.getId(), user.getId());
            }
        }

        PreferredLanguage language = parseLanguage(request.getLanguage());
        if (language == null) {
            language = session.getLanguage();
        }

        ChatMessage userMessage = new ChatMessage(session, MessageSender.USER, request.getMessage(), language);
        ChatMessage savedUserMessage = chatMessageRepository.save(userMessage);

        // Auto-update generic title to a concise title based on first query
        if (session.getSessionTitle() == null || session.getSessionTitle().startsWith("Chat Session -")) {
            String msg = request.getMessage().trim().replaceAll("\\r?\\n", " ");
            String displayTitle = msg.length() > 50 ? msg.substring(0, 47).trim() + "..." : msg;
            session.setSessionTitle(displayTitle);
            session.setUpdatedAt(LocalDateTime.now());
            chatSessionRepository.save(session);
        }

        // 1. Retrieve grounded agriculture context (verified KB + weather + equipment/irrigation + disease safety)
        String farmerDistrict = null;
        if (farmerProfileRepository != null && user.getId() != null) {
            farmerDistrict = farmerProfileRepository.findByUserId(user.getId())
                    .map(FarmerProfile::getDistrict)
                    .orElse(null);
        }
        String verifiedContext = agricultureKnowledgeService.buildGroundedContext(
                request.getMessage(), language, farmerDistrict);

        // 2. Perform safety & responsible AI assessment
        SafetyAssessment safetyAssessment = agricultureSafetyService.evaluateQuery(request.getMessage(), language, verifiedContext);

        String aiText;
        if (safetyAssessment.isOffTopic()) {
            // Off-topic queries receive polite direct redirection without LLM invocation
            aiText = safetyAssessment.getDirectResponse();
        } else {
            // Generate grounded response from AI provider with graceful fallback
            String rawAiText;
            try {
                rawAiText = aiChatService.generateResponse(request.getMessage(), language, verifiedContext);
            } catch (Exception ex) {
                log.warn("AI service provider call failed: {}. Generating grounded fallback response.", ex.getMessage());
                rawAiText = generateFallbackAdvisory(request.getMessage(), language, verifiedContext);
            }
            // Post-process & sanitize response to ensure mandatory expert referrals where appropriate
            aiText = agricultureSafetyService.sanitizeAiResponse(rawAiText, request.getMessage(), language, safetyAssessment);
        }

        ChatMessage aiMessage = new ChatMessage(session, MessageSender.AI, aiText, language);
        ChatMessage savedAiMessage = chatMessageRepository.save(aiMessage);

        return new ChatResponse(session.getId(),
                mapToMessageResponse(savedUserMessage),
                mapToMessageResponse(savedAiMessage));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatSessionResponse> getUserSessions(UserPrincipal principal) {
        User user = resolveUser(principal);
        log.debug("Fetching sessions for user ID={}", user.getId());
        return chatSessionRepository.findByUserIdOrderByUpdatedAtDesc(user.getId())
                .stream()
                .map(this::mapToSessionResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatMessageResponse> getSessionMessages(Long sessionId, UserPrincipal principal) {
        User user = resolveUser(principal);
        log.debug("Fetching messages for session ID={}, user ID={}", sessionId, user.getId());
        ChatSession session = chatSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("ChatSession", "id", sessionId));

        boolean isOwner = session.getUser().getId().equals(user.getId())
                || (user.getMobileNumber() != null && user.getMobileNumber().equals(session.getUser().getMobileNumber()));
        if (!isOwner) {
            log.warn("Access denied: user ID={} attempted to read messages from session ID={}",
                    user.getId(), sessionId);
            throw new AccessDeniedException("You do not have permission to access this chat session.");
        }

        return chatMessageRepository.findByChatSessionIdOrderByTimestampAsc(sessionId)
                .stream()
                .map(this::mapToMessageResponse)
                .collect(Collectors.toList());
    }

    private ChatSessionResponse mapToSessionResponse(ChatSession session) {
        int messageCount = chatMessageRepository.findByChatSessionIdOrderByTimestampAsc(session.getId()).size();
        return new ChatSessionResponse(
                session.getId(),
                session.getSessionTitle(),
                session.getLanguage(),
                session.getCreatedAt(),
                session.getUpdatedAt(),
                messageCount
        );
    }

    private ChatMessageResponse mapToMessageResponse(ChatMessage message) {
        return new ChatMessageResponse(
                message.getId(),
                message.getSender(),
                message.getMessageText(),
                message.getLanguage(),
                message.getTimestamp()
        );
    }

    private PreferredLanguage parseLanguage(String langStr) {
        if (langStr == null || langStr.trim().isEmpty()) {
            return null;
        }
        try {
            return PreferredLanguage.valueOf(langStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            log.debug("Unknown language value '{}', using session default.", langStr);
            return null;
        }
    }

    private String generateFallbackAdvisory(String userQuery, PreferredLanguage language, String verifiedContext) {
        String cleanedContext = sanitizeFallbackContext(verifiedContext);
        if (!cleanedContext.isEmpty()) {
            if (language == PreferredLanguage.MR) {
                return "शेतकरी मित्र, उपलब्ध प्रमाणित कृषी माहितीनुसार खालील मार्गदर्शन उपयुक्त ठरू शकते:\n\n"
                        + cleanedContext
                        + "\n\nटीप: सध्या थेट AI सेवा उपलब्ध नसल्याने हा प्रमाणित संदर्भ सारांश दाखवला आहे. "
                        + "अधिक मार्गदर्शनासाठी जवळच्या कृषी विज्ञान केंद्र (KVK) किंवा किसान कॉल सेंटर (1800-180-1551) शी संपर्क साधा.";
            } else if (language == PreferredLanguage.HI) {
                return "किसान मित्र, उपलब्ध सत्यापित कृषि जानकारी के अनुसार यह मार्गदर्शन उपयोगी हो सकता है:\n\n"
                        + cleanedContext
                        + "\n\nनोट: लाइव AI सेवा अस्थायी रूप से अनुपलब्ध होने के कारण यह सत्यापित सारांश दिखाया गया है। "
                        + "अधिक जानकारी के लिए निकटतम कृषि विज्ञान केंद्र (KVK) या किसान कॉल सेंटर (1800-180-1551) से संपर्क करें।";
            } else {
                return "Farmer Friend, the live AI assistant is temporarily unavailable, so here is verified guidance from our agricultural knowledge base:\n\n"
                        + cleanedContext
                        + "\n\nNote: For confirmation or chemical recommendations, consult your local Krishi Vigyan Kendra (KVK) or Kisan Call Center (1800-180-1551).";
            }
        }
        if (language == PreferredLanguage.MR) {
            return "शेतकरी मित्र, तुमच्या प्रश्नासाठी (" + userQuery + ") सध्या थेट AI सेवा उपलब्ध नाही. कृपया शिफारस केलेली बीजोत्पादन व एकात्मिक कीड व्यवस्थापन पद्धती वापरा आणि अधिक सल्ल्यासाठी स्थानिक कृषी विज्ञान केंद्र (KVK) किंवा किसान कॉल सेंटर (1800-180-1551) शी संपर्क साधा.";
        } else if (language == PreferredLanguage.HI) {
            return "किसान मित्र, आपके प्रश्न (" + userQuery + ") के लिए लाइव AI सेवा अभी उपलब्ध नहीं है। कृपया अनुशंसित एकीकृत फसल व कीट प्रबंधन अपनाएं और अधिक जानकारी के लिए स्थानीय कृषि विज्ञान केंद्र (KVK) या किसान कॉल सेंटर (1800-180-1551) से संपर्क करें।";
        } else {
            return "Dear Farmer, the live AI assistant is currently unavailable for your query (\"" + userQuery + "\"). Please consult your nearest Krishi Vigyan Kendra (KVK) or call the Kisan Call Center (1800-180-1551) and use our Crop Hub, Weather Alerts, and Disease Advisory tools.";
        }
    }

    private String sanitizeFallbackContext(String rawContext) {
        if (rawContext == null || rawContext.trim().isEmpty()) {
            return "";
        }
        return rawContext
                .replace("=== VERIFIED AGRICULTURE KNOWLEDGE BASE ===", "")
                .replace("The following information is retrieved directly from official, verified agricultural advisory records.", "")
                .replace("=== LIVE WEATHER & FARMING PRECAUTION CONTEXT ===", "\n--- Weather Precaution ---")
                .replace("=== EQUIPMENT & IRRIGATION ADVISORY SUMMARY ===", "\n--- Equipment & Irrigation ---")
                .replace("=== DISEASE & PEST ADVISORY SAFETY PRINCIPLES ===", "\n--- Crop Protection Safety ---")
                .replaceAll("Language of Record: [A-Z]+\\R?", "")
                .trim();
    }
}