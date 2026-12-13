package com.apartmentledger.ads;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.rls.SystemScope;
import com.apartmentledger.operations.service.S3StorageService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DS2: house ads. Residents and staff get one ad per placement, picked by weight from the ads
 * running today (IST) for their society or for everyone. Platform admins manage them.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdService {

    /** Screens that never show ads: money, sign-up, codes and account deletion. */
    public static final Set<String> EXCLUDED_SCREENS = Set.of("PAYMENT", "RECEIPT", "REGISTRATION", "OTP", "DELETE_ACCOUNT");

    static final Set<String> PLACEMENTS = Set.of("TOP", "BOTTOM");
    static final Duration CACHE_TTL = Duration.ofMinutes(5);
    static final String VERSION_KEY = "ads:version";
    private static final Pattern SCREEN = Pattern.compile("[A-Z][A-Z0-9_]{0,39}");
    private static final Pattern IMAGE_KEY = Pattern.compile("ads/[0-9a-f-]{36}\\.(png|jpg|webp)");
    private static final Map<String, String> IMAGE_TYPES = Map.of("image/png", "png", "image/jpeg", "jpg", "image/webp", "webp");
    static final long MAX_IMAGE_BYTES = 1024 * 1024;

    private final AdRepository adRepository;
    private final SocietyRepository societyRepository;
    private final S3StorageService s3StorageService;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    /** What the app shows. [imageUrl] is a short-lived signed link, or null. */
    public record AdResponse(UUID id, String title, String body, String imageUrl, String linkUrl, String placement) {}

    /** What is cached per society: the running ads with their weights. */
    record Candidate(UUID id, String title, String body, String imageS3Key, String linkUrl, int weight) {}

    public record AdRequest(UUID societyId, String title, String body, String imageS3Key, String linkUrl, String placement,
                            LocalDate startsOn, LocalDate endsOn, Boolean active, Integer weight) {}

    public record ImageUploadRequest(String contentType, long sizeBytes) {}

    // --- For any signed-in user -------------------------------------------------------------

    public static String normalisePlacement(String placement) {
        String p = placement == null ? "" : placement.trim().toUpperCase(Locale.ROOT);
        if (!PLACEMENTS.contains(p)) throw new BadRequestException("placement must be TOP or BOTTOM");
        return p;
    }

    static String normaliseScreen(String screen) {
        String s = screen == null ? "" : screen.trim().toUpperCase(Locale.ROOT);
        if (!SCREEN.matcher(s).matches()) throw new BadRequestException("screen is required (for example HOME)");
        return s;
    }

    /** One ad for the caller's society, or empty: none running, or a screen that never shows ads. */
    @Transactional(readOnly = true)
    public Optional<AdResponse> pick(UUID societyId, String placement, String screen) {
        String p = normalisePlacement(placement);
        if (EXCLUDED_SCREENS.contains(normaliseScreen(screen))) return Optional.empty();
        List<Candidate> running = running(societyId, p, AppTime.today());
        if (running.isEmpty()) return Optional.empty();
        Candidate c = byWeight(running);
        String imageUrl = c.imageS3Key() == null ? null : s3StorageService.generateDownloadPresignedUrl(c.imageS3Key());
        return Optional.of(new AdResponse(c.id(), c.title(), c.body(), imageUrl, c.linkUrl(), p));
    }

    static Candidate byWeight(List<Candidate> list) {
        int total = list.stream().mapToInt(Candidate::weight).sum();
        int r = ThreadLocalRandom.current().nextInt(total);
        for (Candidate c : list) {
            r -= c.weight();
            if (r < 0) return c;
        }
        return list.get(list.size() - 1);
    }

    /** Cached for 5 minutes per society, placement and day; an edit bumps the version so it shows at once. */
    private List<Candidate> running(UUID societyId, String placement, LocalDate day) {
        String key = null;
        try {
            String version = Optional.ofNullable(redis.opsForValue().get(VERSION_KEY)).orElse("0");
            key = "ads:v" + version + ":" + societyId + ":" + placement + ":" + day;
            String cached = redis.opsForValue().get(key);
            if (cached != null) return objectMapper.readValue(cached, new TypeReference<List<Candidate>>() {});
        } catch (Exception e) {
            log.warn("Ad cache unavailable, reading the database: {}", e.getClass().getSimpleName());
            key = null;
        }
        List<Candidate> list = adRepository.findRunning(societyId, placement, day).stream()
                .map(a -> new Candidate(a.getId(), a.getTitle(), a.getBody(), a.getImageS3Key(), a.getLinkUrl(), a.getWeight()))
                .toList();
        if (key != null) {
            try {
                redis.opsForValue().set(key, objectMapper.writeValueAsString(list), CACHE_TTL);
            } catch (Exception e) {
                log.warn("Could not cache ads: {}", e.getClass().getSimpleName());
            }
        }
        return list;
    }

    // --- Platform admins --------------------------------------------------------------------

    @Transactional(readOnly = true)
    @SystemScope
    public List<Ad> all() {
        return adRepository.findAllByOrderByCreatedAtDesc();
    }

    @Auditable(module = "PLATFORM", action = "CREATE_AD")
    @Transactional
    @SystemScope
    public Ad create(AdRequest request, UUID platformAdminId) {
        Ad ad = new Ad();
        ad.setCreatedBy(platformAdminId);
        apply(ad, request);
        Ad saved = adRepository.save(ad);
        bumpVersion();
        return saved;
    }

    @Auditable(module = "PLATFORM", action = "UPDATE_AD")
    @Transactional
    @SystemScope
    public Ad update(UUID id, AdRequest request) {
        Ad ad = adRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Ad not found"));
        apply(ad, request);
        Ad saved = adRepository.save(ad);
        bumpVersion();
        return saved;
    }

    @Auditable(module = "PLATFORM", action = "DELETE_AD")
    @Transactional
    @SystemScope
    public Ad delete(UUID id) {
        Ad ad = adRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Ad not found"));
        adRepository.delete(ad);
        bumpVersion();
        return ad;
    }

    /** A signed upload link for an ad image (PNG, JPEG or WebP, up to 1 MB) and the key to save with the ad. */
    public Map<String, String> imageUploadUrl(ImageUploadRequest request) {
        String ext = request == null ? null : IMAGE_TYPES.get(String.valueOf(request.contentType()).toLowerCase(Locale.ROOT));
        if (ext == null) throw new BadRequestException("The image must be PNG, JPEG or WebP");
        if (request.sizeBytes() <= 0 || request.sizeBytes() > MAX_IMAGE_BYTES) {
            throw new BadRequestException("The image must be between 1 byte and 1 MB");
        }
        String key = "ads/" + UUID.randomUUID() + "." + ext;
        return Map.of("url", s3StorageService.generateUploadPresignedUrl(key, request.contentType().toLowerCase(Locale.ROOT)),
                "s3Key", key);
    }

    private void apply(Ad ad, AdRequest r) {
        if (r == null) throw new BadRequestException("Request body is required");
        String title = r.title() == null ? "" : r.title().trim();
        if (title.isEmpty() || title.length() > 80) throw new BadRequestException("title must be 1 to 80 characters");
        String body = r.body() == null || r.body().isBlank() ? null : r.body().trim();
        if (body != null && body.length() > 200) throw new BadRequestException("body must be at most 200 characters");
        String link = requireHttps(r.linkUrl());
        if (r.startsOn() == null || r.endsOn() == null) throw new BadRequestException("startsOn and endsOn are required");
        if (r.endsOn().isBefore(r.startsOn())) throw new BadRequestException("endsOn must not be before startsOn");
        int weight = r.weight() == null ? 1 : r.weight();
        if (weight < 1 || weight > 100) throw new BadRequestException("weight must be 1 to 100");
        String image = r.imageS3Key() == null || r.imageS3Key().isBlank() ? null : r.imageS3Key().trim();
        if (image != null && !IMAGE_KEY.matcher(image).matches()) {
            throw new BadRequestException("imageS3Key must come from the ad image upload link");
        }
        if (r.societyId() != null && !societyRepository.existsById(r.societyId())) {
            throw new BadRequestException("Unknown society");
        }
        ad.setSocietyId(r.societyId());
        ad.setTitle(title);
        ad.setBody(body);
        ad.setImageS3Key(image);
        ad.setLinkUrl(link);
        ad.setPlacement(normalisePlacement(r.placement()));
        ad.setStartsOn(r.startsOn());
        ad.setEndsOn(r.endsOn());
        ad.setActive(r.active() == null || r.active());
        ad.setWeight(weight);
        ad.setUpdatedAt(OffsetDateTime.now());
    }

    /** Only absolute https links with a host; the app also refuses anything else. */
    static String requireHttps(String url) {
        String u = url == null ? "" : url.trim();
        try {
            URI uri = new URI(u);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank()
                    && u.length() <= 500 && uri.getRawUserInfo() == null) {
                return u;
            }
        } catch (Exception ignored) {
            // falls through to the error below
        }
        throw new BadRequestException("linkUrl must be an https link");
    }

    private void bumpVersion() {
        try {
            redis.opsForValue().increment(VERSION_KEY);
        } catch (Exception e) {
            log.warn("Could not refresh the ad cache version; cached ads expire within {} minutes", CACHE_TTL.toMinutes());
        }
    }
}
