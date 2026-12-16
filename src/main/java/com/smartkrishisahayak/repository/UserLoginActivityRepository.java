package com.smartkrishisahayak.repository;

import com.smartkrishisahayak.entity.UserLoginActivity;
import com.smartkrishisahayak.entity.enums.SessionStatus;
import com.smartkrishisahayak.entity.enums.UserRole;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserLoginActivityRepository extends JpaRepository<UserLoginActivity, Long>, JpaSpecificationExecutor<UserLoginActivity> {

    Optional<UserLoginActivity> findTopByUserIdAndStatusOrderByLoginTimeDesc(Long userId, SessionStatus status);

    List<UserLoginActivity> findByUserIdOrderByLoginTimeDesc(Long userId);

    /**
     * Dynamically filters login activities using JPA Criteria Specifications
     * so nullable parameters are omitted cleanly on PostgreSQL JDBC.
     */
    default List<UserLoginActivity> findFilteredActivities(
            UserRole role,
            SessionStatus status,
            LocalDateTime fromDate,
            String search,
            Pageable pageable
    ) {
        Specification<UserLoginActivity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("loginTime"), fromDate));
            }
            if (search != null && !search.trim().isEmpty()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                var userJoin = root.join("user");
                predicates.add(cb.or(
                        cb.like(cb.lower(userJoin.get("fullName")), pattern),
                        cb.like(cb.lower(userJoin.get("mobileNumber")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable sortedPageable = pageable != null
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "loginTime"))
                : PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "loginTime"));
        return findAll(spec, sortedPageable).getContent();
    }

    long countByLoginTimeAfter(LocalDateTime timestamp);

    long countByStatus(SessionStatus status);

    @Query("SELECT COUNT(a) FROM UserLoginActivity a WHERE a.loginTime >= :start AND a.loginTime < :end")
    long countBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
