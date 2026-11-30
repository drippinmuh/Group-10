package ca.sfu.cmpt276.marketplace.service;

import ca.sfu.cmpt276.marketplace.model.SellerReview;
import ca.sfu.cmpt276.marketplace.model.UserAccount;
import ca.sfu.cmpt276.marketplace.repository.SellerReviewRepository;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class SellerReviewService {
    private final SellerReviewRepository reviews;
    private final UserAccountRepository users;

    public SellerReviewService(SellerReviewRepository reviews, UserAccountRepository users) {
        this.reviews = reviews;
        this.users = users;
    }

    private UserAccount findSeller(Long sellerId) {
        return users.findById(sellerId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Seller not found"));
    }

    @Transactional(readOnly = true)
    public ReviewPage getReviews(Long sellerId, String viewerEmail) {
        UserAccount seller = findSeller(sellerId);
        List<SellerReview> entries = reviews.findBySeller_IdOrderByCreatedAtDescIdDesc(sellerId);
        boolean ownPage = seller.getEmail().equals(viewerEmail);
        boolean alreadyReviewed = viewerEmail != null && users.findByEmail(viewerEmail)
                .map(viewer -> reviews.existsBySeller_IdAndReviewer_Id(sellerId, viewer.getId()))
                .orElse(false);
        double average = entries.stream().mapToInt(SellerReview::getRating).average().orElse(0);
        return new ReviewPage(seller.getId(), seller.getFullName(), entries, average,
                ownPage, alreadyReviewed);
    }

    @Transactional
    public void addReview(Long sellerId, String reviewerEmail, String ratingValue, String comment) {
        UserAccount seller = findSeller(sellerId);
        UserAccount reviewer = users.findByEmail(reviewerEmail).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Reviewer account not found"));
        if (seller.getId().equals(reviewer.getId())) {
            throw new ReviewException("You cannot review yourself.");
        }
        int rating;
        try {
            rating = Integer.parseInt(ratingValue == null ? "" : ratingValue);
        } catch (NumberFormatException e) {
            throw new ReviewException("Rating must be a whole number from 1 to 5.");
        }
        if (rating < 1 || rating > 5) {
            throw new ReviewException("Rating must be a whole number from 1 to 5.");
        }
        if (comment == null || comment.isBlank() || comment.trim().length() > 500) {
            throw new ReviewException("Review must contain 1 to 500 characters.");
        }
        if (reviews.existsBySeller_IdAndReviewer_Id(sellerId, reviewer.getId())) {
            throw new ReviewException("You have already reviewed this seller.");
        }
        reviews.saveAndFlush(new SellerReview(seller, reviewer, rating, comment.trim()));
    }

    public record ReviewPage(Long sellerId, String sellerName, List<SellerReview> reviews,
                             double average, boolean ownPage, boolean alreadyReviewed) {}

    public static class ReviewException extends RuntimeException {
        public ReviewException(String message) { super(message); }
    }
}
