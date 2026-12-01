package ca.sfu.cmpt276.marketplace;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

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

/** US-23: Unread messages badge and live updates. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class UnreadMessagesTests {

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

    @BeforeEach
    void seed() {
        clearData();
        userService.register("Sam Seller", SELLER, "password123");
        userService.register("Bea Buyer", BUYER, "password123");
        userService.register("Olly Outsider", OUTSIDER, "password123");
        listing = listingService.createListing(SELLER, "CMPT 276 Textbook", "Lightly used",
                new BigDecimal("25.00"), "Textbooks", "Good", "Burnaby", null);
    }

    @AfterEach
    void clearData() {
        messageRepository.deleteAll();
        conversationRepository.deleteAll();
        listingRepository.deleteAll();
        userRepository.deleteAll();
    }

    // UNREAD-01: a new message is unread for the receiver, not for the sender
    @Test
    void newMessageIsUnreadForReceiverOnly() {
        messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        assertEquals(1, messagingService.countUnread(SELLER));
        assertEquals(0, messagingService.countUnread(BUYER));
    }

    // UNREAD-02: the navbar shows the unread count on every page
    @Test
    void navbarShowsUnreadBadge() throws Exception {
        messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/listings").with(user(SELLER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"unread-badge\"")))
                .andExpect(content().string(containsString("1 unread conversations")));
    }

    // UNREAD-03: no badge when everything has been read
    @Test
    void noBadgeWhenNothingUnread() throws Exception {
        messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/listings").with(user(BUYER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"unread-badge\""))));
    }

    // UNREAD-04: opening the conversation marks it as read
    @Test
    void openingConversationMarksItRead() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/messages/" + c.getId()).with(user(SELLER)))
                .andExpect(status().isOk());

        assertEquals(0, messagingService.countUnread(SELLER));
    }

    // UNREAD-04b: the navbar badge on the opened conversation page is already cleared
    @Test
    void badgeClearedOnOpenedConversationPage() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/messages/" + c.getId()).with(user(SELLER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"unread-badge\""))));
    }

    // UNREAD-05: a reply is unread for the other person and read for the person who sent it
    @Test
    void replyFlipsUnreadToOtherPerson() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");
        Thread.sleep(20);

        mockMvc.perform(post("/messages/" + c.getId() + "/reply")
                .param("body", "Yes!")
                .with(user(SELLER)).with(csrf()));

        assertEquals(0, messagingService.countUnread(SELLER));
        assertEquals(1, messagingService.countUnread(BUYER));
    }

    // UNREAD-06: the inbox marks unread conversations with a dot, and the dot goes away once read
    @Test
    void inboxShowsUnreadDot() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/messages").with(user(SELLER)))
                .andExpect(content().string(containsString("class=\"unread-dot\"")));

        mockMvc.perform(get("/messages/" + c.getId()).with(user(SELLER)));

        mockMvc.perform(get("/messages").with(user(SELLER)))
                .andExpect(content().string(not(containsString("class=\"unread-dot\""))));
    }

    // UNREAD-07: unread counts are per conversation, not per message
    @Test
    void countIsPerConversation() throws Exception {
        messagingService.contactSeller(listing.getId(), BUYER, "First");
        Thread.sleep(20);
        messagingService.contactSeller(listing.getId(), BUYER, "Second");

        assertEquals(1, messagingService.countUnread(SELLER));
    }

    // LIVE-01: the updates endpoint returns messages newer than the given id as JSON
    @Test
    void updatesReturnsNewMessages() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Is this available?");

        mockMvc.perform(get("/messages/" + c.getId() + "/updates").param("after", "0").with(user(SELLER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"body\":\"Is this available?\"")))
                .andExpect(content().string(containsString("\"senderName\":\"Bea Buyer\"")))
                .andExpect(content().string(containsString("\"mine\":false")));
    }

    // LIVE-02: nothing new since the last message returns an empty list
    @Test
    void updatesEmptyWhenNothingNew() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Hi");
        Long lastId = messageRepository.findByConversation_IdOrderBySentAtAscIdAsc(c.getId()).get(0).getId();

        mockMvc.perform(get("/messages/" + c.getId() + "/updates")
                        .param("after", lastId.toString()).with(user(SELLER)))
                .andExpect(status().isOk())
                .andExpect(content().string("[]"));
    }

    // LIVE-03: your own messages are flagged as yours
    @Test
    void updatesFlagsOwnMessages() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Hi");

        mockMvc.perform(get("/messages/" + c.getId() + "/updates").param("after", "0").with(user(BUYER)))
                .andExpect(content().string(containsString("\"mine\":true")));
    }

    // LIVE-04: a suggested meetup spot comes through with its map link
    @Test
    void updatesIncludeMeetupSpots() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Where?");
        messagingService.suggestMeetupSpot(c.getId(), SELLER, "W.A.C. Bennett Library",
                "University Drive, Burnaby", 49.2796, -122.9189);

        mockMvc.perform(get("/messages/" + c.getId() + "/updates").param("after", "0").with(user(BUYER)))
                .andExpect(content().string(containsString("\"placeName\":\"W.A.C. Bennett Library\"")))
                .andExpect(content().string(containsString("https://www.openstreetmap.org/?mlat=49.2796")));
    }

    // LIVE-05: checking for updates counts as reading the conversation
    @Test
    void updatesMarkConversationRead() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Hi");

        mockMvc.perform(get("/messages/" + c.getId() + "/updates").with(user(SELLER)))
                .andExpect(status().isOk());

        assertEquals(0, messagingService.countUnread(SELLER));
    }

    // LIVE-06: outsiders can't read someone else's updates
    @Test
    void outsiderCannotGetUpdates() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Private");

        mockMvc.perform(get("/messages/" + c.getId() + "/updates").with(user(OUTSIDER)))
                .andExpect(status().isForbidden());
    }

    // LIVE-07: logged-out visitors are sent to login
    @Test
    void loggedOutUpdatesRedirectToLogin() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Private");

        mockMvc.perform(get("/messages/" + c.getId() + "/updates"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    // LIVE-08: the open chat page tells the script where to check and which message is newest
    @Test
    void chatPageHasPollingData() throws Exception {
        Conversation c = messagingService.contactSeller(listing.getId(), BUYER, "Hi");
        Message last = messageRepository.findByConversation_IdOrderBySentAtAscIdAsc(c.getId()).get(0);

        mockMvc.perform(get("/messages/" + c.getId()).with(user(SELLER)))
                .andExpect(content().string(containsString("data-updates-url=\"/messages/" + c.getId() + "/updates\"")))
                .andExpect(content().string(containsString("data-last-id=\"" + last.getId() + "\"")));
    }
}
