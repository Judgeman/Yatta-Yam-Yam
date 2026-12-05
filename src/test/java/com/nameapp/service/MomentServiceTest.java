package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.MomentService.Anniversary;
import com.nameapp.service.MomentService.Journey;
import com.nameapp.service.MomentService.PaidBack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Milestones, the anniversary card and "everyone has paid you back". */
class MomentServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 12, 0);

    private UserOrderSelectionRepository selectionRepo;
    private PaymentEventRepository paymentEventRepo;
    private AppUserRepository userRepo;
    private MomentService service;

    private AppUser otto;
    private AppUser nik;
    private AppUser paula;
    private AppUser lea;
    private long nextId = 100;

    @BeforeEach
    void setUp() {
        selectionRepo = mock(UserOrderSelectionRepository.class);
        paymentEventRepo = mock(PaymentEventRepository.class);
        userRepo = mock(AppUserRepository.class);
        OrderService orderService = new OrderService(mock(FoodOrderRepository.class), mock(ItemListRepository.class),
                mock(ItemRepository.class), selectionRepo, mock(SelectionItemRepository.class), paymentEventRepo);
        service = new MomentService(selectionRepo, paymentEventRepo, userRepo, orderService);

        otto = user(1L, "Otto");
        nik = user(2L, "Nik");
        paula = user(3L, "Paula");
        lea = user(4L, "Lea");
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private FoodOrder order(LocalDate date, String place, AppUser creator) {
        FoodOrder order = new FoodOrder();
        order.setId(nextId++);
        order.setOrderDate(date);
        order.setPlaceName(place);
        order.setCreator(creator);
        order.setStatus(FoodOrder.OrderStatus.CLOSED);
        return order;
    }

    /** dishes: name, price, quantity, name, price, quantity, … */
    private static UserOrderSelection selection(FoodOrder order, AppUser user, Object... dishes) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.setOrder(order);
        sel.setUser(user);
        for (int i = 0; i < dishes.length; i += 3) {
            Item item = new Item();
            item.setName((String) dishes[i]);
            item.setPrice(new BigDecimal((String) dishes[i + 1]));
            SelectionItem si = new SelectionItem();
            si.setItem(item);
            si.setQuantity((Integer) dishes[i + 2]);
            si.setSelection(sel);
            sel.getItems().add(si);
        }
        order.getSelections().add(sel);
        return sel;
    }

    // ── Milestones ────────────────────────────────────────────────────────────

    @Test
    void theFirstTenthAndRoundOrdersAreMilestones() {
        for (int n : new int[] {1, 10, 25, 50, 100, 150, 250, 500, 1000, 1250, 1500}) {
            assertTrue(MomentService.isMilestone(n), n + " should be a milestone");
        }
        for (int n : new int[] {0, 2, 9, 11, 20, 75, 125, 350, 1100, 1300}) {
            assertFalse(MomentService.isMilestone(n), n + " should not be a milestone");
        }
    }

    @Test
    void ordinalsReadLikeEnglish() {
        assertEquals("1st", MomentService.ordinal(1));
        assertEquals("2nd", MomentService.ordinal(2));
        assertEquals("3rd", MomentService.ordinal(3));
        assertEquals("10th", MomentService.ordinal(10));
        assertEquals("11th", MomentService.ordinal(11));
        assertEquals("12th", MomentService.ordinal(12));
        assertEquals("13th", MomentService.ordinal(13));
        assertEquals("21st", MomentService.ordinal(21));
        assertEquals("22nd", MomentService.ordinal(22));
        assertEquals("100th", MomentService.ordinal(100));
        assertEquals("111th", MomentService.ordinal(111));
        assertEquals("1001st", MomentService.ordinal(1001));
    }

    private List<UserOrderSelection> ordersOf(AppUser user, int count) {
        List<UserOrderSelection> selections = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            selections.add(selection(order(LocalDate.of(2026, 1, 1).plusDays(i), "Pizzeria Roma", otto),
                    user, "Pizza", "8.50", 1));
        }
        return selections;
    }

    @Test
    void aMilestoneIsCelebratedOnce() {
        List<UserOrderSelection> selections = ordersOf(paula, 10);
        when(selectionRepo.findByUser(paula)).thenReturn(selections);

        assertEquals(10, service.celebrateMilestone(paula));
        assertEquals(10, paula.getMilestoneCelebrated());
        verify(userRepo).save(paula);

        // Taking the dish out and back in doesn't celebrate it again
        assertEquals(0, service.celebrateMilestone(paula));
        verify(userRepo, times(1)).save(paula);
    }

    @Test
    void noMilestoneBetweenMilestones() {
        when(selectionRepo.findByUser(paula)).thenReturn(ordersOf(paula, 11));
        assertEquals(0, service.celebrateMilestone(paula));
        verify(userRepo, never()).save(any());
    }

    @Test
    void selectionsWithoutDishesDoNotCount() {
        List<UserOrderSelection> selections = ordersOf(paula, 9);
        // Opened the order but took nothing
        selections.add(selection(order(LocalDate.of(2026, 3, 1), "Pizzeria Roma", otto), paula));
        when(selectionRepo.findByUser(paula)).thenReturn(selections);
        assertEquals(0, service.celebrateMilestone(paula));
    }

    // ── The story so far ──────────────────────────────────────────────────────

    @Test
    void theJourneyTellsHowItStartedAndWhatTheyLike() {
        List<UserOrderSelection> selections = List.of(
                selection(order(LocalDate.of(2026, 1, 16), "Pizzeria Roma", otto), paula,
                        "Tiramisu", "5.00", 1, "Pizza Margherita", "8.50", 2),
                selection(order(LocalDate.of(2026, 2, 3), "Sushi Bar", otto), paula, "Maki", "6.00", 1),
                selection(order(LocalDate.of(2026, 3, 9), "Pizzeria Roma", otto), paula, "Pizza Margherita", "8.50", 1));

        Journey journey = MomentService.journey(selections);

        assertEquals(3, journey.getOrderCount());
        assertEquals(LocalDate.of(2026, 1, 16), journey.getFirstOrder().getOrderDate());
        // The dish they had most of in their first order
        assertEquals("Pizza Margherita", journey.getFirstDish());
        assertEquals(2, journey.getPlaceCount());
        assertEquals("Pizza Margherita", journey.getFavouriteDish().getName());
        assertEquals(3, journey.getFavouriteDish().getCount());
        assertEquals("Pizzeria Roma", journey.getFavouritePlace().getName());
    }

    @Test
    void aFavouriteHasToBeHadMoreThanOnce() {
        Journey journey = MomentService.journey(List.of(
                selection(order(LocalDate.of(2026, 1, 16), "Pizzeria Roma", otto), paula, "Pizza", "8.50", 1)));
        assertEquals(1, journey.getOrderCount());
        assertNull(journey.getFavouriteDish());
        assertNull(journey.getFavouritePlace());

        Journey none = MomentService.journey(List.of());
        assertEquals(0, none.getOrderCount());
        assertNull(none.getFirstOrder());
    }

    // ── Anniversary ───────────────────────────────────────────────────────────

    @Test
    void theAnniversaryShowsOnTheDayAndTheSixDaysAfter() {
        LocalDate joined = LocalDate.of(2025, 12, 5);
        assertEquals(0, MomentService.anniversaryYears(joined, LocalDate.of(2025, 12, 5)));
        assertEquals(0, MomentService.anniversaryYears(joined, LocalDate.of(2026, 12, 4)));
        assertEquals(1, MomentService.anniversaryYears(joined, LocalDate.of(2026, 12, 5)));
        assertEquals(1, MomentService.anniversaryYears(joined, LocalDate.of(2026, 12, 11)));
        assertEquals(0, MomentService.anniversaryYears(joined, LocalDate.of(2026, 12, 12)));
        assertEquals(2, MomentService.anniversaryYears(LocalDate.of(2024, 12, 1), LocalDate.of(2026, 12, 3)));
        // Over New Year
        assertEquals(1, MomentService.anniversaryYears(LocalDate.of(2025, 12, 29), LocalDate.of(2027, 1, 2)));
    }

    @Test
    void leapDayPeopleCelebrateOnThe28th() {
        LocalDate leapDay = LocalDate.of(2024, 2, 29);
        assertEquals(0, MomentService.anniversaryYears(leapDay, LocalDate.of(2025, 2, 27)));
        assertEquals(1, MomentService.anniversaryYears(leapDay, LocalDate.of(2025, 2, 28)));
        assertEquals(1, MomentService.anniversaryYears(leapDay, LocalDate.of(2025, 3, 6)));
        assertEquals(4, MomentService.anniversaryYears(leapDay, LocalDate.of(2028, 2, 29)));
    }

    @Test
    void theAnniversaryCountsFromTheFirstLoginElseTheFirstOrder() {
        when(selectionRepo.findByUser(paula)).thenReturn(List.of(
                selection(order(LocalDate.of(2025, 12, 8), "Pizzeria Roma", otto), paula, "Pizza", "8.50", 1)));

        paula.setRegisteredAt(LocalDate.of(2025, 12, 1));
        Anniversary byLogin = service.anniversary(paula, LocalDate.of(2026, 12, 1));
        assertNotNull(byLogin);
        assertEquals(1, byLogin.getYears());
        assertTrue(byLogin.isOnTheDay());
        assertFalse(byLogin.isSinceFirstOrder());
        assertEquals("2025-12-01+1", byLogin.getKey());

        // Not on 8 December: by the first login the week is over
        assertNull(service.anniversary(paula, LocalDate.of(2026, 12, 8)));

        paula.setRegisteredAt(null);
        Anniversary byOrder = service.anniversary(paula, LocalDate.of(2026, 12, 10));
        assertNotNull(byOrder);
        assertTrue(byOrder.isSinceFirstOrder());
        assertFalse(byOrder.isOnTheDay());
        assertEquals(1, byOrder.getJourney().getOrderCount());
    }

    @Test
    void noAnniversaryForPeopleWhoNeverOrdered() {
        when(selectionRepo.findByUser(lea)).thenReturn(List.of());
        lea.setRegisteredAt(LocalDate.of(2025, 12, 5));
        assertNull(service.anniversary(lea, LocalDate.of(2026, 12, 5)));
    }

    // ── Everyone has paid you back ────────────────────────────────────────────

    private FoodOrder pizzaNight(List<UserOrderSelection> selections) {
        FoodOrder order = order(LocalDate.of(2026, 12, 4), "Pizzeria Roma", otto);
        order.setPaidByName("Nik");
        selections.add(selection(order, otto, "Pizza", "10.00", 1));
        selections.add(selection(order, nik, "Pizza", "8.00", 1));
        selections.add(selection(order, paula, "Pizza", "8.50", 1));
        selections.add(selection(order, lea, "Pasta", "9.00", 1));
        when(selectionRepo.findByOrder(order)).thenReturn(selections);
        return order;
    }

    @Test
    void theCreatorAndThePayeeCelebrateWhenEveryoneHasPaid() {
        List<UserOrderSelection> selections = new ArrayList<>();
        FoodOrder order = pizzaNight(selections);
        order.setTipAmount(new BigDecimal("4.00"));
        // Nik (who paid) needn't pay himself
        selections.stream().filter(s -> s.getUser() != nik).forEach(s -> s.setPaid(true));
        when(paymentEventRepo.findLatestAt(eq(order), any())).thenReturn(NOW.minusHours(3));

        PaidBack forNik = service.paidBack(order, selections, nik, NOW);
        assertNotNull(forNik);
        assertTrue(forNik.isViewerIsPayee());
        assertEquals("Nik", forNik.getPayee());
        assertEquals(3, forNik.getPeople());
        // 10.00 + 8.50 + 9.00 and a €1.00 tip share each
        assertEquals(new BigDecimal("30.50"), forNik.getAmount());
        assertFalse(forNik.isArchivableBy(nik));

        PaidBack forOtto = service.paidBack(order, selections, otto, NOW);
        assertNotNull(forOtto);
        assertFalse(forOtto.isViewerIsPayee());
        assertTrue(forOtto.isArchivableBy(otto));

        assertNull(service.paidBack(order, selections, paula, NOW));
    }

    @Test
    void nothingToCelebrateWhileSomeoneStillOwes() {
        List<UserOrderSelection> selections = new ArrayList<>();
        FoodOrder order = pizzaNight(selections);
        selections.get(0).setPaid(true);
        selections.get(2).setMarkedPaidByOwner(true);
        when(paymentEventRepo.findLatestAt(eq(order), any())).thenReturn(NOW.minusHours(3));

        assertNull(service.paidBack(order, selections, nik, NOW));

        selections.get(3).setPaid(true);
        assertNotNull(service.paidBack(order, selections, nik, NOW));
    }

    @Test
    void oldOrdersAndOrdersNotClosedAreNotCelebrated() {
        List<UserOrderSelection> selections = new ArrayList<>();
        FoodOrder order = pizzaNight(selections);
        selections.forEach(s -> s.setPaid(true));

        when(paymentEventRepo.findLatestAt(eq(order), any()))
                .thenReturn(NOW.minusDays(MomentService.PAID_BACK_DAYS + 1));
        assertNull(service.paidBack(order, selections, nik, NOW));

        when(paymentEventRepo.findLatestAt(eq(order), any())).thenReturn(null);
        assertNull(service.paidBack(order, selections, nik, NOW));

        when(paymentEventRepo.findLatestAt(eq(order), any())).thenReturn(NOW.minusDays(1));
        order.setStatus(FoodOrder.OrderStatus.ARCHIVED);
        assertNull(service.paidBack(order, selections, nik, NOW));
    }

    @Test
    void anOrderOnlyThePayeeAteFromHasNobodyToPayBack() {
        FoodOrder order = order(LocalDate.of(2026, 12, 4), "Pizzeria Roma", otto);
        List<UserOrderSelection> selections = new ArrayList<>(List.of(selection(order, otto, "Pizza", "10.00", 1)));
        when(paymentEventRepo.findLatestAt(eq(order), any())).thenReturn(NOW);
        assertNull(service.paidBack(order, selections, otto, NOW));
    }
}
