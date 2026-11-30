package ca.sfu.cmpt276.marketplace.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "seller_reviews", uniqueConstraints = @UniqueConstraint(
        name = "uk_seller_review_author", columnNames = {"seller_id", "reviewer_id"}))
public class SellerReview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private UserAccount seller;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private UserAccount reviewer;

    @Column(nullable = false)
    private int rating;

    @Column(nullable = false, length = 500)
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected SellerReview() {}

    public SellerReview(UserAccount seller, UserAccount reviewer, int rating, String comment) {
        this.seller = seller;
        this.reviewer = reviewer;
        this.rating = rating;
        this.comment = comment;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public UserAccount getSeller() { return seller; }
    public UserAccount getReviewer() { return reviewer; }
    public int getRating() { return rating; }
    public String getComment() { return comment; }
    public Instant getCreatedAt() { return createdAt; }
}
