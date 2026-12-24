package com.campusbook.booking;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campusbook.page.PageQuery;
import com.campusbook.page.PageResponse;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse create(Authentication authentication, @RequestBody BookingRequest request) {
        return bookingService.create(authentication.getName(), request);
    }

    @GetMapping("/mine")
    public PageResponse<BookingResponse> findMine(Authentication authentication,
                                                  @RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return bookingService.findMine(authentication.getName(), new PageQuery(page, size));
    }

    @GetMapping
    public PageResponse<OwnedBookingResponse> findAll(@RequestParam(required = false) BookingStatus status,
                                                      @RequestParam(required = false) Integer page,
                                                      @RequestParam(required = false) Integer size) {
        return bookingService.findAll(status, new PageQuery(page, size));
    }

    @PostMapping("/{id}/approve")
    public BookingResponse approve(Authentication authentication, @PathVariable Long id) {
        return bookingService.approve(authentication.getName(), id);
    }

    @PostMapping("/{id}/reject")
    public BookingResponse reject(Authentication authentication, @PathVariable Long id,
                                  @RequestBody RejectionRequest request) {
        return bookingService.reject(authentication.getName(), id, request);
    }

    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(Authentication authentication, @PathVariable Long id) {
        return bookingService.cancel(authentication.getName(), id);
    }
}
