package ca.sfu.cmpt276.marketplace.service;

import ca.sfu.cmpt276.marketplace.model.Conversation;
import ca.sfu.cmpt276.marketplace.model.Listing;
import ca.sfu.cmpt276.marketplace.model.ListingStatus;
import ca.sfu.cmpt276.marketplace.model.MeetupLocation;
import ca.sfu.cmpt276.marketplace.model.Message;
import ca.sfu.cmpt276.marketplace.model.UserAccount;
import ca.sfu.cmpt276.marketplace.repository.ConversationRepository;
import ca.sfu.cmpt276.marketplace.repository.ListingRepository;
import ca.sfu.cmpt276.marketplace.repository.MessageRepository;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Service
public class MessagingService {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ListingRepository listingRepository;
    private final UserAccountRepository userRepository;

    public MessagingService(ConversationRepository conversationRepository,
                            MessageRepository messageRepository,
                            ListingRepository listingRepository,
                            UserAccountRepository userRepository) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.listingRepository = listingRepository;
        this.userRepository = userRepository;
    }

    /**
     * US-21: a buyer sends the seller a message about a listing. Reuses the buyer's existing
     * conversation for this listing, or starts a new one.
     */
    @Transactional
    public Conversation contactSeller(Long listingId, String buyerEmail, String text) {
        UserAccount buyer = currentUser(buyerEmail);
        Listing listing = listingRepository.findWithSellerById(listingId)
                .filter(l -> l.getStatus() != ListingStatus.REMOVED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Listing not found"));
        String body = cleanBody(text);

        if (listing.getSeller().getId().equals(buyer.getId())) {
            throw new MessagingException("You can't message yourself about your own listing.");
        }

        Conversation conversation = conversationRepository
                .findByListing_IdAndBuyer_Id(listingId, buyer.getId())
                .orElse(null);
        if (conversation == null) {
            if (listing.getStatus() == ListingStatus.SOLD) {
                throw new MessagingException("This item has been sold, so you can't start a new conversation about it.");
            }
            conversation = conversationRepository.save(new Conversation(listing, buyer));
        }

        addMessage(conversation, buyer, body);
        return conversation;
    }

    /** Loads a conversation and its messages. Only the buyer and the seller may see it. */
    @Transactional(readOnly = true)
    public ConversationThread getConversation(Long conversationId, String email) {
        Conversation conversation = conversationRepository.findWithDetailsById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        if (!conversation.isParticipant(email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return new ConversationThread(conversation,
                messageRepository.findByConversation_IdOrderBySentAtAscIdAsc(conversationId));
    }

    /** US-22: the user's conversations for the inbox, most recent activity first. */
    @Transactional(readOnly = true)
    public List<ConversationSummary> getInbox(String email) {
        UserAccount user = currentUser(email);
        return conversationRepository
                .findByBuyer_IdOrSeller_IdOrderByLastMessageAtDesc(user.getId(), user.getId())
                .stream()
                .map(c -> new ConversationSummary(
                        c,
                        c.getBuyer().getId().equals(user.getId()) ? c.getSeller() : c.getBuyer(),
                        messageRepository.findFirstByConversation_IdOrderBySentAtDescIdDesc(c.getId())
                                .orElse(null),
                        c.isUnreadFor(email)))
                .toList();
    }

    /** US-23: open a conversation in the Messages page and mark it as read for this user. */
    @Transactional
    public ConversationThread openConversation(Long conversationId, String email) {
        Conversation conversation = findForParticipant(conversationId, email);
        conversation.markReadBy(email, Instant.now());
        return new ConversationThread(conversation,
                messageRepository.findByConversation_IdOrderBySentAtAscIdAsc(conversationId));
    }

    /**
     * US-23: messages newer than {@code afterId}, for the open chat to add without reloading.
     * Seeing them counts as reading them.
     */
    @Transactional
    public List<Message> getNewMessages(Long conversationId, String email, Long afterId) {
        Conversation conversation = findForParticipant(conversationId, email);
        conversation.markReadBy(email, Instant.now());
        return messageRepository.findByConversation_IdAndIdGreaterThanOrderBySentAtAscIdAsc(
                conversationId, afterId == null ? 0L : afterId);
    }

    /** US-23: number of conversations with messages this user hasn't seen, for the navbar badge. */
    @Transactional(readOnly = true)
    public long countUnread(String email) {
        return conversationRepository.countUnreadFor(email);
    }

    private Conversation findForParticipant(Long conversationId, String email) {
        Conversation conversation = conversationRepository.findWithDetailsById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        if (!conversation.isParticipant(email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return conversation;
    }

    /** US-22: reply inside an existing conversation. Only the buyer and the seller may reply. */
    @Transactional
    public Message reply(Long conversationId, String email, String text) {
        Conversation conversation = openConversationForSending(conversationId, email);
        String body = cleanBody(text);
        return addMessage(conversation, currentUser(email), body);
    }

    /**
     * US-24: share a meetup spot in a conversation. The place comes from the meetup search page,
     * but it arrives as form fields, so every value is checked again here.
     */
    @Transactional
    public Message suggestMeetupSpot(Long conversationId, String email, String name, String address,
                                     Double latitude, Double longitude) {
        Conversation conversation = openConversationForSending(conversationId, email);

        String cleanName = name == null ? "" : name.trim();
        String cleanAddress = address == null ? "" : address.trim();
        if (cleanName.isEmpty() || cleanName.length() > 200 || cleanAddress.length() > 500) {
            throw new MessagingException("That meetup spot isn't valid. Please search again.");
        }
        if (latitude == null || longitude == null
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new MessagingException("That meetup spot isn't valid. Please search again.");
        }

        MeetupLocation place = new MeetupLocation(cleanName, cleanAddress, latitude, longitude);
        Message message = messageRepository.save(
                Message.meetupSuggestion(conversation, currentUser(email), place));
        conversation.recordMessage(message.getSentAt(), email);
        return message;
    }

    /** Shared checks before sending into a conversation: it exists, you're in it, and it's open. */
    private Conversation openConversationForSending(Long conversationId, String email) {
        Conversation conversation = conversationRepository.findWithDetailsById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        if (!conversation.isParticipant(email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (conversation.getListing().getStatus() == ListingStatus.REMOVED) {
            throw new MessagingException("This listing has been removed, so this conversation is closed.");
        }
        return conversation;
    }

    private Message addMessage(Conversation conversation, UserAccount sender, String body) {
        Message message = messageRepository.save(new Message(conversation, sender, body));
        conversation.recordMessage(message.getSentAt(), sender.getEmail());
        return message;
    }

    private String cleanBody(String text) {
        String body = text == null ? "" : text.trim();
        if (body.isEmpty()) {
            throw new MessagingException("Write a message before sending.");
        }
        if (body.length() > Message.MAX_LENGTH) {
            throw new MessagingException("Messages must be " + Message.MAX_LENGTH + " characters or fewer.");
        }
        return body;
    }

    private UserAccount currentUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User account not found"));
    }
}