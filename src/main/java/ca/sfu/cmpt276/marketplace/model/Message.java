package ca.sfu.cmpt276.marketplace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** One message in a conversation. */
@Entity
@Table(name = "messages")
public class Message {

    public static final int MAX_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UserAccount sender;

    @Column(nullable = false, length = MAX_LENGTH)
    private String body;

    @Column(nullable = false, updatable = false)
    private Instant sentAt;

    // US-24: set only when this message suggests a meetup spot; null for normal messages.
    @Column(length = 200)
    private String placeName;

    @Column(length = 500)
    private String placeAddress;

    private Double placeLatitude;

    private Double placeLongitude;

    protected Message() {
    }

    public Message(Conversation conversation, UserAccount sender, String body) {
        this.conversation = conversation;
        this.sender = sender;
        this.body = body;
        this.sentAt = Instant.now();
    }

    /** US-24: a message that suggests a meetup spot found with the Nominatim search. */
    public static Message meetupSuggestion(Conversation conversation, UserAccount sender, MeetupLocation place) {
        Message message = new Message(conversation, sender, "Suggested a meetup spot: " + place.name());
        message.placeName = place.name();
        message.placeAddress = place.address();
        message.placeLatitude = place.latitude();
        message.placeLongitude = place.longitude();
        return message;
    }

    public boolean isMeetupSuggestion() {
        return placeName != null;
    }

    /** OpenStreetMap link for a suggested spot, or null for a normal message. */
    public String getPlaceMapUrl() {
        if (!isMeetupSuggestion()) {
            return null;
        }
        return new MeetupLocation(placeName, placeAddress, placeLatitude, placeLongitude).mapUrl();
    }

    public String getPlaceName() {
        return placeName;
    }

    public String getPlaceAddress() {
        return placeAddress;
    }

    public Double getPlaceLatitude() {
        return placeLatitude;
    }

    public Double getPlaceLongitude() {
        return placeLongitude;
    }

    public Long getId() {
        return id;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public UserAccount getSender() {
        return sender;
    }

    public String getBody() {
        return body;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}