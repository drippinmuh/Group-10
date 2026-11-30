package ca.sfu.cmpt276.marketplace;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ca.sfu.cmpt276.marketplace.model.Conversation;
import ca.sfu.cmpt276.marketplace.model.Listing;
import ca.sfu.cmpt276.marketplace.model.Message;
import ca.sfu.cmpt276.marketplace.repository.ConversationRepository;
import ca.sfu.cmpt276.marketplace.repository.ListingRepository;
import ca.sfu.cmpt276.marketplace.repository.MessageRepository;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import ca.sfu.cmpt276.marketplace.service.ListingService;
import ca.sfu.cmpt276.marketplace.service.MessagingService;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;

/** US-24: Suggest a meetup spot in a conversation. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class MeetupSuggestionTests {

    private static final String SELLER = "seller@sfu.ca";
    private static final String BUYER = "buyer@sfu.ca";
    private static final String OUTSIDER = "outsider@sfu.ca";

    @Autowired private MockMvc mockMvc;
    @Autowired private MessagingService messagingService;
    @Autowired private ListingService listingService;
    @Autowired private UserAccountService userService;
    @Autowired private MessageRepository messageRepository;
    @Autowired private ConversationRepository conversationRepository;
    @Autowired private ListingRepository listingRepository;
    @Autowired private UserAccountRepository userRepository;

    private Listing listing;
    private Conversation conversation;

    @BeforeEach
    void seed() {
        clearData();
        userService.register("Sam Seller", SELLER, "password123");
        userService.register("Bea Buyer", BUYER, "password123");
        userService.register("Olly Outsider", OUTSIDER, "password123");
        listing = listingService.createListing(SELLER, "CMPT 276 Textbook", "Lightly used",
                new BigDecimal("25.00"), "Textbooks", "Good", "Burnaby", null);
        conversation = messagingService.contactSeller(listing.getId(), BUYER, "Where should we meet?");
    }

    @AfterEach
    void clearData() {
        messageRepository.deleteAll();
        conversationRepository.deleteAll();
        listingRepository.deleteAll();
        userRepository.deleteAll();
    }

    /** A POST that suggests the W.A.C. Bennett Library, like the meetup page's form sends. */
    private MockHttpServletRequestBuilder suggestLibrary() {
        return post("/messages/" + conversation.getId() + "/suggest-spot")
                .param("name", "W.A.C. Bennett Library")
                .param("address", "W.A.C. Bennett Library, University Drive, Burnaby")
                .param("latitude", "49.2796")
                .param("longitude", "-122.9189");
    }

    private List<Message> messages() {
        return messageRepository.findByConversation_IdOrderBySentAtAscIdAsc(conversation.getId());
    }

    // SPOT-01: suggesting a spot saves it in the conversation and returns to the chat
    @Test
    void suggestSpotSavesPlaceMessage() throws Exception {
        mockMvc.perform(suggestLibrary().with(user(SELLER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/messages/" + conversation.getId()));

        List<Message> messages = messages();
        assertEquals(2, messages.size());
        Message suggestion = messages.get(1);
        assertTrue(suggestion.isMeetupSuggestion());
        assertEquals("W.A.C. Bennett Library", suggestion.getPlaceName());
        assertEquals(49.2796, suggestion.getPlaceLatitude(), 0.00001);
        assertEquals("Suggested a meetup spot: W.A.C. Bennett Library", suggestion.getBody());
    }

    // SPOT-02: the other person sees the spot as a card with a map link
    @Test
    void otherPersonSeesSpotCard() throws Exception {
        mockMvc.perform(suggestLibrary().with(user(SELLER)).with(csrf()));

        mockMvc.perform(get("/messages/" + conversation.getId()).with(user(BUYER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Suggested meetup spot")))
                .andExpect(content().string(containsString("W.A.C. Bennett Library, University Drive, Burnaby")))
                .andExpect(content().string(containsString("https://www.openstreetmap.org/?mlat=49.2796")));
    }

    // SPOT-03: the inbox preview says a spot was suggested
    @Test
    void inboxPreviewShowsSuggestion() throws Exception {
        mockMvc.perform(suggestLibrary().with(user(SELLER)).with(csrf()));

        mockMvc.perform(get("/messages").with(user(BUYER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Suggested a meetup spot: W.A.C. Bennett Library")));
    }

    // SPOT-04: outsiders cannot suggest spots in someone else's conversation
    @Test
    void outsiderCannotSuggest() throws Exception {
        mockMvc.perform(suggestLibrary().with(user(OUTSIDER)).with(csrf()))
                .andExpect(status().isForbidden());
        assertEquals(1, messages().size());
    }

    // SPOT-05: suggestions without a CSRF token are rejected
    @Test
    void suggestWithoutCsrfIsRejected() throws Exception {
        mockMvc.perform(suggestLibrary().with(user(SELLER)))
                .andExpect(status().isForbidden());
        assertEquals(1, messages().size());
    }

    // SPOT-06: logged-out visitors are sent to login
    @Test
    void loggedOutSuggestRedirectsToLogin() throws Exception {
        mockMvc.perform(suggestLibrary().with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertEquals(1, messages().size());
    }

    // SPOT-07: coordinates outside the valid range are rejected
    @Test
    void invalidCoordinatesAreRejected() throws Exception {
        mockMvc.perform(post("/messages/" + conversation.getId() + "/suggest-spot")
                        .param("name", "Nowhere")
                        .param("address", "Nowhere")
                        .param("latitude", "200")
                        .param("longitude", "-122.9")
                        .with(user(SELLER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("replyError", "That meetup spot isn't valid. Please search again."));
        assertEquals(1, messages().size());
    }

    // SPOT-08: a blank place name is rejected
    @Test
    void blankNameIsRejected() throws Exception {
        mockMvc.perform(post("/messages/" + conversation.getId() + "/suggest-spot")
                        .param("name", "  ")
                        .param("address", "Somewhere")
                        .param("latitude", "49.28")
                        .param("longitude", "-122.92")
                        .with(user(SELLER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("replyError", "That meetup spot isn't valid. Please search again."));
        assertEquals(1, messages().size());
    }

    // SPOT-09: conversations about removed listings are closed to suggestions too
    @Test
    void removedListingBlocksSuggestion() throws Exception {
        listingService.adminRemoveListing(listing.getId());

        mockMvc.perform(suggestLibrary().with(user(SELLER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("replyError",
                        "This listing has been removed, so this conversation is closed."));
        assertEquals(1, messages().size());
    }

    // SPOT-10: the chat header links to the meetup search for this listing's campus and conversation
    @Test
    void chatLinksToMeetupSearch() throws Exception {
        mockMvc.perform(get("/messages/" + conversation.getId()).with(user(BUYER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/meetup-locations?campus=Burnaby")))
                .andExpect(content().string(containsString("conversationId=" + conversation.getId())))
                .andExpect(content().string(containsString("Find a meetup spot")));
    }

    // SPOT-11: suggesting in a missing conversation returns 404
    @Test
    void suggestInMissingConversationReturnsNotFound() throws Exception {
        mockMvc.perform(post("/messages/999999/suggest-spot")
                        .param("name", "Library")
                        .param("address", "Burnaby")
                        .param("latitude", "49.28")
                        .param("longitude", "-122.92")
                        .with(user(SELLER)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    // SPOT-12: a normal text message is not shown as a spot card
    // (checks for the card's class in the HTML; the page's script also mentions the card text)
    @Test
    void normalMessageIsNotASpotCard() throws Exception {
        mockMvc.perform(get("/messages/" + conversation.getId()).with(user(BUYER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(" spot-card\""))));
    }
}
