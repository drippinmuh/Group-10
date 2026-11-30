package ca.sfu.cmpt276.marketplace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import ca.sfu.cmpt276.marketplace.model.Listing;
import ca.sfu.cmpt276.marketplace.repository.ListingRepository;
import ca.sfu.cmpt276.marketplace.repository.UserAccountRepository;
import ca.sfu.cmpt276.marketplace.service.ImageStorageService;
import ca.sfu.cmpt276.marketplace.service.ListingException;
import ca.sfu.cmpt276.marketplace.service.ListingService;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class ListingImageTests {

    private static final String SELLER_EMAIL = "seller@sfu.ca";
    private static final String OTHER_EMAIL = "other@sfu.ca";
    private static final String OLD = "https://test-bucket.s3.us-west-2.amazonaws.com/listings/old.png";
    private static final String UPLOADED = "https://test-bucket.s3.us-west-2.amazonaws.com/listings/new.png";
    private static final MockMultipartFile PNG = new MockMultipartFile("image", "photo.png", "image/png",
            new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0});

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private UserAccountService userService;

    @Autowired
    private ListingService listingService;

    @MockitoSpyBean
    private ListingRepository listingRepository;

    @MockitoBean
    private ImageStorageService imageStorage;

    @BeforeEach
    void seed() {
        listingRepository.deleteAll();
        userRepository.deleteAll();
        userService.register("Sam Seller", SELLER_EMAIL, "password123");
    }

    @AfterEach
    void clearListings() {
        listingRepository.deleteAll();
    }

    private MockMultipartHttpServletRequestBuilder createRequest(String title) {
        MockMultipartHttpServletRequestBuilder request = multipart("/listings");
        request.param("title", title)
                .param("description", "Stewart 8th edition")
                .param("price", "25.00")
                .with(csrf())
                .with(user(SELLER_EMAIL));
        return request;
    }

    private Listing onlyListing() {
        List<Listing> all = listingRepository.findAll();
        assertEquals(1, all.size());
        return all.get(0);
    }

    @Test
    void createWithImageStoresUploadedUrl() throws Exception {
        when(imageStorage.upload(any())).thenReturn(UPLOADED);

        mockMvc.perform(createRequest("Calculus Textbook").file(PNG))
                .andExpect(status().is3xxRedirection());

        assertEquals(UPLOADED, onlyListing().getImageUrl());
    }

    @Test
    void createWithoutImageDoesNotCallStorage() throws Exception {
        mockMvc.perform(createRequest("Calculus Textbook"))
                .andExpect(status().is3xxRedirection());

        assertNull(onlyListing().getImageUrl());
        verify(imageStorage, never()).upload(any());
    }

    @Test
    void createWithEmptyFileInputDoesNotCallStorage() throws Exception {
        // A browser submits an empty part when the seller leaves the file input blank.
        MockMultipartFile blank = new MockMultipartFile("image", "", "application/octet-stream", new byte[0]);

        mockMvc.perform(createRequest("Calculus Textbook").file(blank))
                .andExpect(status().is3xxRedirection());

        assertNull(onlyListing().getImageUrl());
        verify(imageStorage, never()).upload(any());
    }

    @Test
    void createWithBlankTitleDoesNotUpload() throws Exception {
        mockMvc.perform(createRequest("  ").file(PNG))
                .andExpect(status().isOk())
                .andExpect(view().name("listing-form"))
                .andExpect(model().attribute("error", "Title cannot be empty"));

        verify(imageStorage, never()).upload(any());
        assertEquals(0, listingRepository.count());
    }

    @Test
    void createWithInvalidImageShowsFormError() throws Exception {
        when(imageStorage.upload(any()))
                .thenThrow(new ListingException("Image must be a JPEG, PNG, or WebP file."));

        mockMvc.perform(createRequest("Calculus Textbook").file(PNG))
                .andExpect(status().isOk())
                .andExpect(view().name("listing-form"))
                .andExpect(model().attribute("error", "Image must be a JPEG, PNG, or WebP file."))
                .andExpect(model().attribute("title", "Calculus Textbook"));

        assertEquals(0, listingRepository.count());
    }

    // ----- Edit -----

    private Listing seedListingWithImage(String imageUrl) {
        Listing listing = listingService.createListing(SELLER_EMAIL, "Calculus Textbook", "Stewart 8th edition",
                new BigDecimal("25.00"), null, null, null, null);
        listing.setImageUrl(imageUrl);
        return listingRepository.save(listing);
    }

    private MockMultipartHttpServletRequestBuilder editRequest(Long id, String email) {
        return editRequest(id, email, "Calculus Textbook");
    }

    private MockMultipartHttpServletRequestBuilder editRequest(Long id, String email, String title) {
        MockMultipartHttpServletRequestBuilder request = multipart("/listings/{id}/edit", id);
        request.param("title", title)
                .param("description", "Stewart 8th edition")
                .param("price", "20.00")
                .with(csrf())
                .with(user(email));
        return request;
    }

    private String imageUrlOf(Long id) {
        return listingRepository.findById(id).orElseThrow().getImageUrl();
    }

    @Test
    void editWithNewImageReplacesAndDeletesOld() throws Exception {
        Listing listing = seedListingWithImage(OLD);
        when(imageStorage.upload(any())).thenReturn(UPLOADED);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL).file(PNG))
                .andExpect(status().is3xxRedirection());

        assertEquals(UPLOADED, imageUrlOf(listing.getId()));
        verify(imageStorage).delete(OLD);
    }

    @Test
    void editWithoutFileKeepsImage() throws Exception {
        Listing listing = seedListingWithImage(OLD);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL))
                .andExpect(status().is3xxRedirection());

        assertEquals(OLD, imageUrlOf(listing.getId()));
        verify(imageStorage, never()).upload(any());
        verify(imageStorage, never()).delete(any());
    }

    @Test
    void editWithEmptyFileInputKeepsImage() throws Exception {
        // What a real browser sends when the seller leaves the file input blank.
        Listing listing = seedListingWithImage(OLD);
        MockMultipartFile blank = new MockMultipartFile("image", "", "application/octet-stream", new byte[0]);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL).file(blank))
                .andExpect(status().is3xxRedirection());

        assertEquals(OLD, imageUrlOf(listing.getId()));
        verify(imageStorage, never()).upload(any());
        verify(imageStorage, never()).delete(any());
    }

    @Test
    void editListingThatHasNoImageWorks() throws Exception {
        Listing listing = seedListingWithImage(null);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL))
                .andExpect(status().is3xxRedirection());

        assertNull(imageUrlOf(listing.getId()));
        verify(imageStorage, never()).delete(any());
    }

    @Test
    void editWithRemoveImageClearsAndDeletes() throws Exception {
        Listing listing = seedListingWithImage(OLD);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL).param("removeImage", "true"))
                .andExpect(status().is3xxRedirection());

        assertNull(imageUrlOf(listing.getId()));
        verify(imageStorage).delete(OLD);
    }

    @Test
    void editByNonOwnerIsForbiddenAndUploadsNothing() throws Exception {
        Listing listing = seedListingWithImage(OLD);
        userService.register("Olly Other", OTHER_EMAIL, "password123");

        mockMvc.perform(editRequest(listing.getId(), OTHER_EMAIL).file(PNG))
                .andExpect(status().isForbidden());

        verify(imageStorage, never()).upload(any());
        assertEquals(OLD, imageUrlOf(listing.getId()));
    }

    @Test
    void editWithBlankTitleShowsErrorAndCurrentImage() throws Exception {
        Listing listing = seedListingWithImage(OLD);

        mockMvc.perform(editRequest(listing.getId(), SELLER_EMAIL, "  ").file(PNG))
                .andExpect(status().isOk())
                .andExpect(view().name("listing-form"))
                .andExpect(model().attribute("error", "Title cannot be empty"))
                .andExpect(model().attribute("currentImageUrl", OLD));

        verify(imageStorage, never()).upload(any());
    }

    @Test
    void editFormShowsCurrentImage() throws Exception {
        Listing listing = seedListingWithImage(OLD);

        mockMvc.perform(get("/listings/{id}/edit", listing.getId()).with(user(SELLER_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(OLD)))
                .andExpect(content().string(containsString("name=\"removeImage\"")))
                .andExpect(content().string(containsString("enctype=\"multipart/form-data\"")));
    }

    @Test
    void editFormShowsFlashError() throws Exception {
        Listing listing = seedListingWithImage(OLD);

        mockMvc.perform(get("/listings/{id}/edit", listing.getId()).with(user(SELLER_EMAIL))
                        .flashAttr("error", "Image must be 5 MB or smaller."))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Image must be 5 MB or smaller.")));
    }

    @Test
    void newFormShowsFlashError() throws Exception {
        mockMvc.perform(get("/listings/new").with(user(SELLER_EMAIL))
                        .flashAttr("error", "Image must be 5 MB or smaller."))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Image must be 5 MB or smaller.")));
    }

    @Test
    void editFormForListingWithoutImageHasNoRemoveCheckbox() throws Exception {
        Listing listing = seedListingWithImage(null);

        mockMvc.perform(get("/listings/{id}/edit", listing.getId()).with(user(SELLER_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("removeImage"))));
    }

    @Test
    void createDeletesUploadedImageWhenSaveFails() {
        when(imageStorage.upload(any())).thenReturn(UPLOADED);
        doThrow(new DataIntegrityViolationException("boom")).when(listingRepository).save(any());

        assertThrows(DataIntegrityViolationException.class, () -> listingService.createListing(
                SELLER_EMAIL, "T", "D", BigDecimal.ONE, null, null, null, PNG));

        verify(imageStorage).delete(UPLOADED);
    }
}
