package ca.sfu.cmpt276.marketplace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import ca.sfu.cmpt276.marketplace.model.Listing;
import ca.sfu.cmpt276.marketplace.repository.ListingRepository;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import ca.sfu.cmpt276.marketplace.service.ListingService;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;

/**
 * Sends real oversized uploads through Tomcat, the way a browser does.
 * MockMvc skips Tomcat's size limits, so only a real server shows what the seller sees.
 *
 * Expected behaviour:
 * - Over 5 MB but under the multipart limit: the form comes back with the size error and the typed fields kept.
 * - Over the multipart limit: Spring Security's CSRF check fails to read the body, so the request ends in
 *   a 413 error page. That page must be friendly HTML, not the default error page.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UploadLimitEndToEndTests {

    private static final String EMAIL = "seller@sfu.ca";
    private static final String PASSWORD = "password123";
    private static final String TOO_LARGE = "Image must be 5 MB or smaller.";
    private static final int MB = 1024 * 1024;
    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");

    @LocalServerPort
    private int port;

    @Autowired
    private UserAccountService userService;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private ListingRepository listingRepository;

    @Autowired
    private ListingService listingService;

    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        listingRepository.deleteAll();
        userRepository.deleteAll();
        userService.register("Sam Seller", EMAIL, PASSWORD);
        client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        logIn();
    }

    @Test
    void sevenMegabytePhotoOnCreateShowsFormErrorAndKeepsFields() throws Exception {
        String csrf = csrfFrom(get("/listings/new").body());

        HttpResponse<String> response = postMultipart("/listings", csrf, "My Unique Title", new byte[7 * MB]);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains(TOO_LARGE), "form did not show the size error");
        assertTrue(response.body().contains("value=\"My Unique Title\""), "typed title was lost");
        assertEquals(0, listingRepository.count());
    }

    @Test
    void sevenMegabytePhotoOnEditShowsFormErrorAndLeavesListingUnchanged() throws Exception {
        Listing listing = listingService.createListing(EMAIL, "Original Title", "Stewart 8th edition",
                new BigDecimal("25.00"), null, null, null, null);
        String editPath = "/listings/" + listing.getId() + "/edit";
        String csrf = csrfFrom(get(editPath).body());

        HttpResponse<String> response = postMultipart(editPath, csrf, "Changed Title", new byte[7 * MB]);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains(TOO_LARGE), "form did not show the size error");
        assertEquals("Original Title", listingRepository.findById(listing.getId()).orElseThrow().getTitle());
    }

    @Test
    void hugeUploadShowsFriendlyTooLargePage() throws Exception {
        String csrf = csrfFrom(get("/listings/new").body());

        HttpResponse<String> response = postMultipart("/listings", csrf, "Big", new byte[25 * MB]);

        assertEquals(413, response.statusCode());
        String contentType = response.headers().firstValue("Content-Type").orElse("");
        assertTrue(contentType.startsWith("text/html"), "Content-Type: " + contentType);
        assertTrue(response.body().contains("5 MB or smaller"), "413 page did not explain the limit");
        assertFalse(response.body().contains("Whitelabel Error Page"), "default error page was shown");
        assertEquals(0, listingRepository.count());
    }

    private void logIn() throws Exception {
        String csrf = csrfFrom(get("/login").body());
        String form = "email=" + enc(EMAIL) + "&password=" + enc(PASSWORD) + "&_csrf=" + enc(csrf);
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(url("/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(302, response.statusCode());
        assertFalse(response.headers().firstValue("Location").orElse("").contains("error"), "login failed");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(url(path)).header("Accept", "text/html").GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    // Mirrors listing-form.html: the CSRF token and text fields come before the file, and the browser asks for HTML.
    private HttpResponse<String> postMultipart(String path, String csrf, String title, byte[] file) throws Exception {
        String boundary = "----testboundary";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        field(body, boundary, "_csrf", csrf);
        field(body, boundary, "title", title);
        field(body, boundary, "description", "Stewart 8th edition");
        field(body, boundary, "price", "25.00");
        body.writeBytes(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"image\"; filename=\"big.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(file);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return client.send(HttpRequest.newBuilder(url(path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "text/html")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void field(ByteArrayOutputStream body, String boundary, String name, String value) {
        body.writeBytes(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private static String csrfFrom(String html) {
        Matcher m = CSRF.matcher(html);
        assertTrue(m.find(), "no CSRF token on page");
        return m.group(1);
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
