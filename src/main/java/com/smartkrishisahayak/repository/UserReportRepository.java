package com.smartkrishisahayak.repository;

import com.smartkrishisahayak.entity.UserReport;
import com.smartkrishisahayak.entity.enums.ReportCategory;
import com.smartkrishisahayak.entity.enums.ReportStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
public interface UserReportRepository extends JpaRepository<UserReport, Long>, JpaSpecificationExecutor<UserReport> {

    List<UserReport> findByUserIdOrderByCreatedAtDesc(Long userId);

    /**
     * Dynamically filters user reports using JPA Criteria Specifications
     * so nullable parameters are omitted cleanly on PostgreSQL JDBC.
     */
    default List<UserReport> findFilteredReports(
            ReportStatus status,
            ReportCategory category,
            String search,
            Pageable pageable
    ) {
        Specification<UserReport> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (search != null && !search.trim().isEmpty()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                var userJoin = root.join("user");
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(userJoin.get("fullName")), pattern),
                        cb.like(cb.lower(userJoin.get("mobileNumber")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable sortedPageable = pageable != null
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "createdAt"))
                : PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "createdAt"));
        return findAll(spec, sortedPageable).getContent();
    }

    long countByStatus(ReportStatus status);

    long countByCategory(ReportCategory category);
}
