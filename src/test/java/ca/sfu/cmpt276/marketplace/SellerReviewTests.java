package ca.sfu.cmpt276.marketplace;

import ca.sfu.cmpt276.marketplace.model.UserAccount;
import ca.sfu.cmpt276.marketplace.repository.SellerReviewRepository;
import ca.sfu.cmpt276.marketplace.service.ListingService;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SellerReviewTests {
    private static final String SELLER = "review-seller@sfu.ca";
    private static final String BUYER = "review-buyer@sfu.ca";
    private static final String OTHER = "review-other@sfu.ca";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserAccountService users;
    @Autowired private ListingService listings;
    @Autowired private SellerReviewRepository reviews;
    private UserAccount seller;

    @BeforeEach
    void setUp() {
        seller = users.register("Review Seller", SELLER, "password123");
        users.register("Review Buyer", BUYER, "password123");
        users.register("Other Buyer", OTHER, "password123");
    }

    private String url() { return "/sellers/" + seller.getId() + "/reviews"; }

    private ResultActions submit(String email, String rating, String comment) throws Exception {
        return mockMvc.perform(post(url()).with(user(email)).with(csrf())
                .param("rating", rating).param("comment", comment));
    }

    private int count() {
        return reviews.findBySeller_IdOrderByCreatedAtDescIdDesc(seller.getId()).size();
    }

    @Test
    void authenticatedUserCanSubmitReview() throws Exception {
        submit(BUYER, "5", "  Helpful seller  ")
                .andExpect(redirectedUrl(url()))
                .andExpect(flash().attribute("message", "Review submitted successfully."));
        var saved = reviews.findBySeller_IdOrderByCreatedAtDescIdDesc(seller.getId());
        assertEquals(1, saved.size());
        assertEquals(5, saved.get(0).getRating());
        assertEquals("Helpful seller", saved.get(0).getComment());
        assertEquals(BUYER, saved.get(0).getReviewer().getEmail());
    }

    @Test
    void publicPageDisplaysAverageAndReviews() throws Exception {
        submit(BUYER, "5", "Helpful seller");
        submit(OTHER, "3", "Good communication");
        mockMvc.perform(get(url())).andExpect(status().isOk())
                .andExpect(content().string(containsString("4.0 / 5")))
                .andExpect(content().string(containsString("(2 reviews)")))
                .andExpect(content().string(containsString("Helpful seller")))
                .andExpect(content().string(containsString("Good communication")))
                .andExpect(content().string(not(containsString("Submit Review"))));
    }

    @Test
    void emptyPageDoesNotShowAZeroStarRating() throws Exception {
        mockMvc.perform(get(url())).andExpect(status().isOk())
                .andExpect(content().string(containsString("No reviews yet.")))
                .andExpect(content().string(not(containsString("0.0 / 5"))));
    }

    @Test
    void anonymousSubmissionRequiresLogin() throws Exception {
        mockMvc.perform(post(url()).with(csrf()).param("rating", "5").param("comment", "Great"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertEquals(0, count());
    }

    @Test
    void submissionWithoutCsrfIsForbidden() throws Exception {
        mockMvc.perform(post(url()).with(user(BUYER)).param("rating", "5").param("comment", "Great"))
                .andExpect(status().isForbidden());
        assertEquals(0, count());
    }

    @Test
    void selfReviewIsRejected() throws Exception {
        submit(SELLER, "5", "Myself").andExpect(redirectedUrl(url()))
                .andExpect(flash().attribute("error", "You cannot review yourself."));
        mockMvc.perform(get(url()).with(user(SELLER))).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Submit Review"))));
        assertEquals(0, count());
    }

    @Test
    void duplicateReviewIsRejected() throws Exception {
        submit(BUYER, "5", "First review");
        submit(BUYER, "1", "Second review").andExpect(redirectedUrl(url()))
                .andExpect(flash().attribute("error", "You have already reviewed this seller."));
        mockMvc.perform(get(url()).with(user(BUYER))).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Submit Review"))));
        assertEquals(1, count());
    }

    @Test
    void invalidRatingsAreRejected() throws Exception {
        for (String rating : new String[]{"0", "6", "1.5", "abc", ""}) {
            submit(BUYER, rating, "Valid comment").andExpect(redirectedUrl(url()))
                    .andExpect(flash().attribute("error", "Rating must be a whole number from 1 to 5."));
        }
        assertEquals(0, count());
    }

    @Test
    void invalidCommentsAreRejected() throws Exception {
        for (String comment : new String[]{"   ", "x".repeat(501)}) {
            submit(BUYER, "5", comment).andExpect(redirectedUrl(url()))
                    .andExpect(flash().attribute("error", "Review must contain 1 to 500 characters."));
        }
        assertEquals(0, count());
    }

    @Test
    void unknownSellerReturnsNotFound() throws Exception {
        String missing = "/sellers/" + Long.MAX_VALUE + "/reviews";
        mockMvc.perform(get(missing)).andExpect(status().isNotFound());
        mockMvc.perform(post(missing).with(user(BUYER)).with(csrf())
                .param("rating", "5").param("comment", "Great")).andExpect(status().isNotFound());
    }

    @Test
    void reviewsAreScopedToTheSelectedSeller() throws Exception {
        submit(BUYER, "5", "Only for first seller");
        Long otherId = users.findByEmail(OTHER).getId();
        mockMvc.perform(get("/sellers/" + otherId + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No reviews yet.")))
                .andExpect(content().string(not(containsString("Only for first seller"))));
    }

    @Test
    void listingDetailsLinksToSellerReviews() throws Exception {
        var listing = listings.createListing(SELLER, "Review test book", "Good condition",
                new BigDecimal("10.00"), "Books", "Good", "Burnaby", null);
        mockMvc.perform(get("/listings/" + listing.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString(url())))
                .andExpect(content().string(containsString("View Seller Reviews")));
    }
}
