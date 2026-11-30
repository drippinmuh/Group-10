package ca.sfu.cmpt276.marketplace.repository;

import ca.sfu.cmpt276.marketplace.model.SellerReview;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SellerReviewRepository extends JpaRepository<SellerReview, Long> {
    boolean existsBySeller_IdAndReviewer_Id(Long sellerId, Long reviewerId);

    @EntityGraph(attributePaths = "reviewer")
    List<SellerReview> findBySeller_IdOrderByCreatedAtDescIdDesc(Long sellerId);
}
