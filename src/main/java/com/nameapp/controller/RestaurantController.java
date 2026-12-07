package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Contact;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.OpeningHours;
import com.nameapp.model.Restaurant;
import com.nameapp.service.AppUserService;
import com.nameapp.service.ContactService;
import com.nameapp.service.RestaurantService;
import com.nameapp.service.RestaurantService.RestaurantException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/restaurants")
public class RestaurantController {

    private final RestaurantService restaurantService;
    private final ContactService contactService;
    private final AppUserService userService;
    // The restaurants' clock (TimeConfig), for "Open now"
    private final Clock clock;

    public RestaurantController(RestaurantService restaurantService, ContactService contactService,
                                AppUserService userService, Clock clock) {
        this.restaurantService = restaurantService;
        this.contactService = contactService;
        this.userService = userService;
        this.clock = clock;
    }

    // ── Helper: redirect to home, preserving the intended URL in session ────────

    private String redirectToHome(HttpServletRequest request) {
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            String uri = request.getRequestURI();
            String query = request.getQueryString();
            request.getSession().setAttribute("redirectAfterLogin",
                    query != null ? uri + "?" + query : uri);
        }
        return "redirect:/";
    }

    // ── Helper: get current user from cookie ─────────────────────────────────

    private Optional<AppUser> currentUser(HttpServletRequest request) {
        if (request.getCookies() == null) return Optional.empty();
        return Arrays.stream(request.getCookies())
                .filter(c -> "nameapp_user".equals(c.getName()))
                .map(c -> {
                    try {
                        String name = java.net.URLDecoder.decode(c.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                        return userService.findByName(name).orElse(null);
                    } catch (Exception e) { return null; }
                })
                .filter(Objects::nonNull)
                .findFirst();
    }

    private static FoodOrder.Location parseLocation(String location) {
        if (location == null || location.isBlank()) return null;
        try { return FoodOrder.Location.valueOf(location.trim().toUpperCase()); } catch (IllegalArgumentException e) { return null; }
    }

    // Only allow redirects to local paths so the form can't be abused as an open redirect
    private static String safeReturnTo(String returnTo) {
        if (returnTo != null && returnTo.startsWith("/") && !returnTo.startsWith("//")
                && !returnTo.startsWith("/\\")) return returnTo;
        return "/restaurants";
    }

    // ── Restaurant list ───────────────────────────────────────────────────────

    @GetMapping
    public String list(HttpServletRequest request, Model model,
                       @RequestParam(required = false) String location) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        FoodOrder.Location locationFilter = parseLocation(location);
        List<Restaurant> restaurants = restaurantService.getAll().stream()
                .filter(r -> locationFilter == null || r.getLocation() == locationFilter)
                .collect(Collectors.toList());

        model.addAttribute("user", user.get());
        model.addAttribute("restaurants", restaurants);
        model.addAttribute("orderCounts", restaurantService.getOrderCounts());
        model.addAttribute("itemLists", restaurantService.getItemListsByRestaurant());
        model.addAttribute("locations", FoodOrder.Location.values());
        // For "Open now" and today's line in the opening hours: the time where the restaurants are
        LocalDateTime now = LocalDateTime.now(clock);
        model.addAttribute("now", now);
        model.addAttribute("today", now.getDayOfWeek());
        model.addAttribute("selectedLocation", locationFilter != null ? locationFilter.name() : null);
        model.addAttribute("returnTo", locationFilter != null ? "/restaurants?location=" + locationFilter.name() : "/restaurants");
        return "restaurants";
    }

    // ── Create and edit ───────────────────────────────────────────────────────

    @GetMapping("/new")
    public String createForm(HttpServletRequest request, Model model,
                             @RequestParam(required = false) String returnTo,
                             @RequestParam(required = false) String location) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        Restaurant restaurant = new Restaurant();
        restaurant.setLocation(parseLocation(location));
        return form(user.get(), restaurant, returnTo, model);
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, HttpServletRequest request, Model model,
                           @RequestParam(required = false) String returnTo) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        Optional<Restaurant> restaurant = restaurantService.find(id);
        if (restaurant.isEmpty()) return "redirect:/restaurants";
        return form(user.get(), restaurant.get(), returnTo, model);
    }

    private String form(AppUser user, Restaurant restaurant, String returnTo, Model model) {
        // Phone book entries to link, by location; the restaurant's own one is among them
        Map<String, List<Contact>> contactGroups = new LinkedHashMap<>();
        for (Contact c : contactService.getAllContacts()) {
            contactGroups.computeIfAbsent(Restaurant.locationName(c.getLocation()), k -> new ArrayList<>()).add(c);
        }
        model.addAttribute("user", user);
        model.addAttribute("restaurant", restaurant);
        model.addAttribute("contactGroups", contactGroups);
        // Address and numbers per entry, so the form can show those of the entry picked
        Map<String, Map<String, Object>> contactDetails = new HashMap<>();
        for (List<Contact> group : contactGroups.values()) {
            for (Contact c : group) {
                Map<String, Object> details = new HashMap<>();
                details.put("address", c.getAddress() != null ? c.getAddress() : "");
                details.put("phones", new ArrayList<>(c.getPhoneNumbers()));
                contactDetails.put(String.valueOf(c.getId()), details);
            }
        }
        model.addAttribute("contactDetails", contactDetails);
        model.addAttribute("locations", FoodOrder.Location.values());
        model.addAttribute("returnTo", safeReturnTo(returnTo));
        model.addAttribute("orderCount", restaurant.getId() != null
                ? restaurantService.getOrderCounts().getOrDefault(restaurant.getId(), 0L) : 0L);
        model.addAttribute("listCount", restaurant.getId() != null
                ? restaurantService.getItemListsByRestaurant().getOrDefault(restaurant.getId(), List.of()).size() : 0);
        model.addAttribute("maxHoursRanges", OpeningHours.MAX_RANGES_PER_DAY);
        model.addAttribute("maxHoursNote", Restaurant.MAX_HOURS_NOTE_LENGTH);
        model.addAttribute("newContact", RestaurantService.NEW_CONTACT);
        model.addAttribute("noContact", RestaurantService.NO_CONTACT);
        return "restaurant-edit";
    }

    // The form's time ranges, read as sent (empty times included), so that the n-th day,
    // opening and closing time belong to the same range
    private static OpeningHours openingHours(HttpServletRequest request) {
        return RestaurantService.openingHours(values(request, "hoursDay"), values(request, "hoursOpens"),
                values(request, "hoursCloses"));
    }

    private static List<String> values(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values != null ? Arrays.asList(values) : List.of();
    }

    @PostMapping("/new")
    public String create(@RequestParam String name,
                         @RequestParam(required = false) String location,
                         @RequestParam(required = false) String contactChoice,
                         @RequestParam(required = false) String detailsFor,
                         @RequestParam(required = false) String address,
                         @RequestParam(required = false) List<String> phoneNumbers,
                         @RequestParam(required = false) String hoursNote,
                         @RequestParam(required = false) String returnTo,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        try {
            restaurantService.save(new Restaurant(), name, parseLocation(location), contactChoice, detailsFor,
                    address, phoneNumbers, openingHours(request), hoursNote);
        } catch (RestaurantException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("returnTo", safeReturnTo(returnTo));
            return "redirect:/restaurants/new";
        }
        return "redirect:" + safeReturnTo(returnTo);
    }

    @PostMapping("/{id}/edit")
    public String edit(@PathVariable Long id,
                       @RequestParam String name,
                       @RequestParam(required = false) String location,
                       @RequestParam(required = false) String contactChoice,
                       @RequestParam(required = false) String detailsFor,
                       @RequestParam(required = false) String address,
                       @RequestParam(required = false) List<String> phoneNumbers,
                       @RequestParam(required = false) String hoursNote,
                       @RequestParam(required = false) String returnTo,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<Restaurant> restaurant = restaurantService.find(id);
        if (restaurant.isEmpty()) return "redirect:/restaurants";
        try {
            restaurantService.save(restaurant.get(), name, parseLocation(location), contactChoice, detailsFor,
                    address, phoneNumbers, openingHours(request), hoursNote);
        } catch (RestaurantException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("returnTo", safeReturnTo(returnTo));
            return "redirect:/restaurants/" + id + "/edit";
        }
        return "redirect:" + safeReturnTo(returnTo);
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         @RequestParam(required = false) String returnTo,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        restaurantService.find(id).ifPresent(r -> {
            try {
                restaurantService.delete(r);
                redirect.addFlashAttribute("message", "\"" + r.getName() + "\" was deleted.");
            } catch (RestaurantException e) {
                redirect.addFlashAttribute("error", e.getMessage());
            }
        });
        return "redirect:" + safeReturnTo(returnTo);
    }

    // ── Assign restaurants to orders (hidden page, not linked anywhere) ───────

    // Value of the "New restaurant…" option (fragments/restaurant-select.html)
    private static final String NEW_RESTAURANT = "new";

    // Orders from before restaurants existed have only the place typed in by hand.
    // Here they get their restaurant, grouped by what was typed; orders that already
    // have one can be moved to another restaurant.

    @GetMapping("/assign")
    public String assignPage(HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        List<RestaurantService.PlaceGroup> groups = restaurantService.getOrdersWithoutRestaurant();
        model.addAttribute("user", user.get());
        model.addAttribute("groups", groups);
        model.addAttribute("ordersWithoutRestaurant", groups.stream().mapToInt(g -> g.getOrders().size()).sum());
        model.addAttribute("restaurantGroups", restaurantService.getAllByLocation());
        model.addAttribute("assigned", restaurantService.getOrdersByRestaurant());
        model.addAttribute("locations", FoodOrder.Location.values());
        return "restaurant-assign";
    }

    @PostMapping("/assign")
    public String assign(@RequestParam(required = false) List<Long> orderIds,
                         @RequestParam(required = false) String restaurantId,
                         @RequestParam(required = false) String newRestaurantName,
                         @RequestParam(required = false) String newRestaurantLocation,
                         @RequestParam(required = false, defaultValue = "false") boolean keepOldText,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        if (orderIds == null || orderIds.isEmpty()) {
            redirect.addFlashAttribute("error", "Tick at least one order.");
            return "redirect:/restaurants/assign";
        }
        try {
            Restaurant restaurant;
            if (NEW_RESTAURANT.equals(restaurantId)) {
                FoodOrder.Location location = parseLocation(newRestaurantLocation);
                if (location == null) throw new RestaurantException("Choose the new restaurant's location.");
                restaurant = restaurantService.findOrCreate(newRestaurantName, location);
            } else {
                restaurant = parseId(restaurantId).flatMap(restaurantService::find)
                        .orElseThrow(() -> new RestaurantException("Choose a restaurant."));
            }
            RestaurantService.Assigned assigned = restaurantService.assign(orderIds, restaurant, keepOldText);
            int changed = assigned.orders();
            String lists = assigned.movedLists().stream()
                    .map(l -> "\"" + l.getName() + "\"").collect(Collectors.joining(", "));
            redirect.addFlashAttribute("message", (changed == 1 ? "1 order now belongs" : changed + " orders now belong")
                    + " to \"" + restaurant.getName() + "\""
                    + (restaurant.getLocation() != null ? " (" + restaurant.getLocationName() + ")." : ".")
                    + (lists.isEmpty() ? "" : " Their item list " + lists + (assigned.movedLists().size() == 1
                            ? " moved along, as no other restaurant's orders use it."
                            : " moved along, as no other restaurant's orders use them.")));
        } catch (RestaurantException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/restaurants/assign";
    }

    private static Optional<Long> parseId(String value) {
        if (value == null) return Optional.empty();
        try {
            return Optional.of(Long.parseLong(value.trim()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
