package ca.sfu.cmpt276.marketplace;

import ca.sfu.cmpt276.marketplace.model.UserAccount;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import ca.sfu.cmpt276.marketplace.service.ProfileException;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class ProfileTests {

    private static final String ALICE = "alice@sfu.ca";
    private static final String BOB = "bob@sfu.ca";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserAccountService service;
    @Autowired private UserAccountRepository repository;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        service.register("Alice Smith", ALICE, "password123");
        service.register("Bob Jones", BOB, "password123");
    }

    @AfterEach
    void tearDown() {
        repository.deleteAll();
    }

    private UserAccount load(String email) {
        return repository.findByEmail(email).orElseThrow();
    }

    @Test
    void guestIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void guestCannotUpdateProfile() throws Exception {
        mockMvc.perform(post("/profile").with(csrf()).param("fullName", "Hacker").param("campus", "Surrey"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertEquals("Alice Smith", load(ALICE).getFullName());
        assertEquals("Bob Jones", load(BOB).getFullName());
    }

    @Test
    void profilePageShowsOwnAccountInformation() throws Exception {
        mockMvc.perform(get("/profile").with(user(ALICE)))
                .andExpect(status().isOk())
                .andExpect(view().name("profile"))
                .andExpect(content().string(containsString("Alice Smith")))
                .andExpect(content().string(containsString(ALICE)))
                .andExpect(content().string(containsString("Not set")))
                .andExpect(content().string(containsString("Student")))
                .andExpect(content().string(not(containsString("Bob Jones"))))
                .andExpect(content().string(not(containsString("password"))));
    }

    @Test
    void userCanUpdateNameAndCampus() throws Exception {
        mockMvc.perform(post("/profile").with(user(ALICE)).with(csrf())
                        .param("fullName", "  Alice Cooper  ").param("campus", "Surrey"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Profile updated."));

        UserAccount alice = load(ALICE);
        assertEquals("Alice Cooper", alice.getFullName());
        assertEquals("Surrey", alice.getCampus());

        mockMvc.perform(get("/profile").with(user(ALICE)))
                .andExpect(content().string(containsString("Alice Cooper")))
                .andExpect(content().string(containsString("<option value=\"Surrey\" selected=\"selected\">")));
    }

    @Test
    void userCanClearPreferredCampus() throws Exception {
        service.updateProfile(ALICE, "Alice Smith", "Burnaby");
        mockMvc.perform(post("/profile").with(user(ALICE)).with(csrf())
                        .param("fullName", "Alice Smith").param("campus", ""))
                .andExpect(redirectedUrl("/profile"));
        assertNull(load(ALICE).getCampus());
    }

    @Test
    void updateOnlyAffectsLoggedInUser() throws Exception {
        mockMvc.perform(post("/profile").with(user(ALICE)).with(csrf())
                        .param("fullName", "Changed").param("campus", "Vancouver")
                        .param("email", BOB))
                .andExpect(redirectedUrl("/profile"));
        assertEquals("Bob Jones", load(BOB).getFullName());
        assertNull(load(BOB).getCampus());
        assertEquals(ALICE, load(ALICE).getEmail());
    }

    @Test
    void blankNameIsRejectedAndNothingChanges() throws Exception {
        mockMvc.perform(post("/profile").with(user(ALICE)).with(csrf())
                        .param("fullName", "   ").param("campus", "Surrey"))
                .andExpect(status().isOk())
                .andExpect(view().name("profile"))
                .andExpect(content().string(containsString("Full name is required.")));
        assertEquals("Alice Smith", load(ALICE).getFullName());
        assertNull(load(ALICE).getCampus());
    }

    @Test
    void invalidCampusIsRejected() throws Exception {
        mockMvc.perform(post("/profile").with(user(ALICE)).with(csrf())
                        .param("fullName", "Alice Smith").param("campus", "Richmond"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Please choose a valid campus.")));
        assertNull(load(ALICE).getCampus());
    }

    @Test
    void nameLongerThan100CharactersIsRejected() {
        assertThrows(ProfileException.class, () -> service.updateProfile(ALICE, "a".repeat(101), null));
        assertEquals("Alice Smith", service.updateProfile(ALICE, "Alice Smith", null).getFullName());
        assertEquals(100, service.updateProfile(ALICE, "a".repeat(100), null).getFullName().length());
    }

    @Test
    void missingCsrfTokenIsForbidden() throws Exception {
        mockMvc.perform(post("/profile").with(user(ALICE))
                        .param("fullName", "Changed").param("campus", "Surrey"))
                .andExpect(status().isForbidden());
        assertEquals("Alice Smith", load(ALICE).getFullName());
    }

    @Test
    void nameIsHtmlEscapedOnProfilePage() throws Exception {
        service.updateProfile(ALICE, "<script>alert(1)</script>", null);
        mockMvc.perform(get("/profile").with(user(ALICE)))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(content().string(containsString("&lt;script&gt;")));
    }

    @Test
    void loginStillWorksAfterProfileUpdate() throws Exception {
        service.updateProfile(ALICE, "Alice Cooper", "Vancouver");
        mockMvc.perform(formLogin("/login").user("email", ALICE).password("password123"))
                .andExpect(authenticated().withUsername(ALICE))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void navbarLinksToProfileForLoggedInUser() throws Exception {
        mockMvc.perform(get("/").with(user(ALICE)))
                .andExpect(content().string(containsString("href=\"/profile\"")));
        mockMvc.perform(get("/"))
                .andExpect(content().string(not(containsString("href=\"/profile\""))));
    }
}
