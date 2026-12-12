import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Interview-oriented, in-memory Splitwise implementation.
 * Compile: javac SplitwiseApp.java
 * Run:     java SplitwiseApp
 *
 * Balance convention: balances[scope][debtorId][creditorId] = amount debtor owes creditor.
 * All monetary values are rounded to 2 decimal places.
 */
public class SplitwiseApp {
    private static final int MONEY_SCALE = 2;
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private static BigDecimal money(BigDecimal value) {
        Objects.requireNonNull(value, "amount cannot be null");
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static void requirePositive(BigDecimal amount, String field) {
        if (money(amount).compareTo(ZERO) <= 0) throw new IllegalArgumentException(field + " must be positive");
    }

    enum SplitType { EQUAL, EXACT, PERCENTAGE }

    record User(String id, String name, String email) {
        User {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("user id is required");
            if (name == null || name.isBlank()) throw new IllegalArgumentException("user name is required");
            if (email == null || email.isBlank()) throw new IllegalArgumentException("email is required");
        }
    }

    record Split(String userId, BigDecimal amount) {
        Split {
            if (userId == null || userId.isBlank()) throw new IllegalArgumentException("split user is required");
            amount = money(amount);
            if (amount.compareTo(ZERO) < 0) throw new IllegalArgumentException("split cannot be negative");
        }
    }

    record Expense(String id, String scopeId, String description, BigDecimal total,
                   String paidByUserId, List<Split> splits, Instant createdAt) {
        Expense {
            if (id == null || scopeId == null || description == null || description.isBlank())
                throw new IllegalArgumentException("invalid expense details");
            total = money(total);
            requirePositive(total, "expense total");
            Objects.requireNonNull(paidByUserId, "payer is required");
            splits = List.copyOf(splits);
            Objects.requireNonNull(createdAt);
            BigDecimal sum = splits.stream().map(Split::amount).reduce(ZERO, BigDecimal::add);
            if (sum.compareTo(total) != 0) throw new IllegalArgumentException("split total " + sum + " does not equal expense total " + total);
        }
    }

    record Settlement(String id, String scopeId, String debtorId, String creditorId,
                      BigDecimal amount, Instant createdAt) {
        Settlement {
            amount = money(amount);
            requirePositive(amount, "settlement amount");
            if (debtorId.equals(creditorId)) throw new IllegalArgumentException("cannot settle with yourself");
        }
    }

    record SuggestedPayment(String fromUserId, String toUserId, BigDecimal amount) {}

    interface SplitStrategy {
        List<Split> calculate(BigDecimal total, List<String> userIds, List<BigDecimal> values);
    }

    static void validateParticipants(BigDecimal total, List<String> userIds) {
        requirePositive(total, "total");
        if (userIds == null || userIds.isEmpty()) throw new IllegalArgumentException("at least one participant is required");
        if (userIds.stream().anyMatch(id -> id == null || id.isBlank())) throw new IllegalArgumentException("participant id cannot be blank");
        if (new HashSet<>(userIds).size() != userIds.size()) throw new IllegalArgumentException("duplicate participants are not allowed");
    }

    static class EqualSplit implements SplitStrategy {
        public List<Split> calculate(BigDecimal total, List<String> users, List<BigDecimal> ignored) {
            validateParticipants(total, users);
            BigDecimal amount = total.divide(BigDecimal.valueOf(users.size()), 2, RoundingMode.DOWN);
            List<Split> result = new ArrayList<>();
            BigDecimal allocated = ZERO;
            for (int i = 0; i < users.size(); i++) {
                BigDecimal share = (i == users.size() - 1) ? total.subtract(allocated) : amount;
                result.add(new Split(users.get(i), share));
                allocated = allocated.add(share);
            }
            return List.copyOf(result);
        }
    }

    static class ExactSplit implements SplitStrategy {
        public List<Split> calculate(BigDecimal total, List<String> users, List<BigDecimal> values) {
            validateParticipants(total, users);
            if (values == null || values.size() != users.size()) throw new IllegalArgumentException("provide one exact amount per participant");
            List<Split> result = new ArrayList<>();
            BigDecimal sum = ZERO;
            for (int i = 0; i < users.size(); i++) {
                BigDecimal value = money(values.get(i));
                if (value.compareTo(ZERO) < 0) throw new IllegalArgumentException("exact split cannot be negative");
                result.add(new Split(users.get(i), value));
                sum = sum.add(value);
            }
            if (sum.compareTo(money(total)) != 0) throw new IllegalArgumentException("exact split amounts must add up to total");
            return List.copyOf(result);
        }
    }

    static class PercentageSplit implements SplitStrategy {
        public List<Split> calculate(BigDecimal total, List<String> users, List<BigDecimal> values) {
            validateParticipants(total, users);
            if (values == null || values.size() != users.size()) throw new IllegalArgumentException("provide one percentage per participant");
            BigDecimal percentageSum = values.stream().map(v -> Objects.requireNonNull(v, "percentage")).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (percentageSum.compareTo(HUNDRED) != 0) throw new IllegalArgumentException("percentages must add up to 100");
            List<Split> result = new ArrayList<>();
            BigDecimal allocated = ZERO;
            for (int i = 0; i < users.size(); i++) {
                BigDecimal percentage = values.get(i);
                if (percentage.compareTo(BigDecimal.ZERO) < 0) throw new IllegalArgumentException("percentage cannot be negative");
                BigDecimal share = (i == users.size() - 1)
                        ? money(total).subtract(allocated)
                        : money(total.multiply(percentage).divide(HUNDRED, 2, RoundingMode.DOWN));
                result.add(new Split(users.get(i), share));
                allocated = allocated.add(share);
            }
            return List.copyOf(result);
        }
    }

    static class SplitFactory {
        static SplitStrategy get(SplitType type) {
            return switch (Objects.requireNonNull(type)) {
                case EQUAL -> new EqualSplit();
                case EXACT -> new ExactSplit();
                case PERCENTAGE -> new PercentageSplit();
            };
        }
    }

    interface ExpenseObserver { void onExpense(Expense expense); }
    interface SettlementObserver { void onSettlement(Settlement settlement); }

    static class ConsoleNotificationObserver implements ExpenseObserver, SettlementObserver {
        public void onExpense(Expense e) {
            System.out.println("[NOTIFY] Expense added: " + e.description() + " | " + e.total() + " | payer=" + e.paidByUserId());
        }
        public void onSettlement(Settlement s) {
            System.out.println("[NOTIFY] " + s.debtorId() + " paid " + s.amount() + " to " + s.creditorId());
        }
    }

    static class Group {
        private final String id;
        private final String name;
        private final Set<String> memberIds = ConcurrentHashMap.newKeySet();
        Group(String id, String name) { this.id = id; this.name = name; }
        String id() { return id; }
        String name() { return name; }
        Set<String> members() { return Set.copyOf(memberIds); }
        void addMember(String userId) {
            if (!memberIds.add(userId)) throw new IllegalArgumentException("user is already a group member");
        }
        void removeMember(String userId) {
            if (!memberIds.contains(userId)) throw new IllegalArgumentException("user is not a group member");
        }
        boolean contains(String userId) { return memberIds.contains(userId); }
    }

    /** Central balance ledger. A positive entry means debtor owes creditor. */
    static class BalanceService {
        // scope -> debtor -> creditor -> amount
        private final Map<String, Map<String, Map<String, BigDecimal>>> ledger = new ConcurrentHashMap<>();

        public synchronized void addDebt(String scope, String debtor, String creditor, BigDecimal rawAmount) {
            BigDecimal amount = money(rawAmount);
            if (amount.compareTo(ZERO) < 0) throw new IllegalArgumentException("debt cannot be negative");
            if (amount.compareTo(ZERO) == 0 || debtor.equals(creditor)) return;
            Map<String, Map<String, BigDecimal>> scopeLedger = ledger.computeIfAbsent(scope, k -> new HashMap<>());
            BigDecimal reverse = get(scopeLedger, creditor, debtor);
            BigDecimal net = amount.subtract(reverse);
            if (net.compareTo(ZERO) >= 0) {
                put(scopeLedger, creditor, debtor, ZERO);
                put(scopeLedger, debtor, creditor, net);
            } else {
                put(scopeLedger, debtor, creditor, ZERO);
                put(scopeLedger, creditor, debtor, net.negate());
            }
        }

        public synchronized void settle(String scope, String debtor, String creditor, BigDecimal rawAmount) {
            BigDecimal amount = money(rawAmount);
            requirePositive(amount, "settlement amount");
            Map<String, Map<String, BigDecimal>> scopeLedger = ledger.get(scope);
            if (scopeLedger == null) throw new IllegalArgumentException("no outstanding balance in this scope");
            BigDecimal outstanding = get(scopeLedger, debtor, creditor);
            if (amount.compareTo(outstanding) > 0) throw new IllegalArgumentException("settlement exceeds outstanding debt: " + outstanding);
            put(scopeLedger, debtor, creditor, outstanding.subtract(amount));
        }

        public synchronized BigDecimal outstanding(String scope, String debtor, String creditor) {
            Map<String, Map<String, BigDecimal>> m = ledger.get(scope);
            return m == null ? ZERO : get(m, debtor, creditor);
        }

        public synchronized Map<String, Map<String, BigDecimal>> snapshot(String scope) {
            Map<String, Map<String, BigDecimal>> source = ledger.getOrDefault(scope, Map.of());
            Map<String, Map<String, BigDecimal>> copy = new TreeMap<>();
            source.forEach((debtor, creditors) -> {
                Map<String, BigDecimal> inner = new TreeMap<>();
                creditors.forEach((creditor, amount) -> { if (amount.compareTo(ZERO) > 0) inner.put(creditor, amount); });
                if (!inner.isEmpty()) copy.put(debtor, Collections.unmodifiableMap(inner));
            });
            return Collections.unmodifiableMap(copy);
        }

        private BigDecimal get(Map<String, Map<String, BigDecimal>> m, String debtor, String creditor) {
            return m.getOrDefault(debtor, Map.of()).getOrDefault(creditor, ZERO);
        }
        private void put(Map<String, Map<String, BigDecimal>> m, String debtor, String creditor, BigDecimal amount) {
            Map<String, BigDecimal> row = m.computeIfAbsent(debtor, k -> new HashMap<>());
            if (amount.compareTo(ZERO) == 0) row.remove(creditor); else row.put(creditor, money(amount));
            if (row.isEmpty()) m.remove(debtor);
        }
    }

    static class DebtSimplifier {
        /** Returns a valid greedy settlement plan; it does not mutate the ledger. */
        static List<SuggestedPayment> simplify(Map<String, Map<String, BigDecimal>> ledger) {
            Map<String, BigDecimal> net = new HashMap<>();
            for (var debtorEntry : ledger.entrySet()) {
                String debtor = debtorEntry.getKey();
                net.putIfAbsent(debtor, ZERO);
                for (var creditorEntry : debtorEntry.getValue().entrySet()) {
                    String creditor = creditorEntry.getKey();
                    BigDecimal amount = money(creditorEntry.getValue());
                    net.merge(debtor, amount.negate(), BigDecimal::add);
                    net.merge(creditor, amount, BigDecimal::add);
                }
            }
            List<Map.Entry<String, BigDecimal>> debtors = new ArrayList<>();
            List<Map.Entry<String, BigDecimal>> creditors = new ArrayList<>();
            for (var e : net.entrySet()) {
                if (e.getValue().compareTo(ZERO) < 0) debtors.add(Map.entry(e.getKey(), e.getValue().negate()));
                else if (e.getValue().compareTo(ZERO) > 0) creditors.add(Map.entry(e.getKey(), e.getValue()));
            }
            debtors.sort(Map.Entry.comparingByValue(Comparator.reverseOrder()));
            creditors.sort(Map.Entry.comparingByValue(Comparator.reverseOrder()));
            List<SuggestedPayment> result = new ArrayList<>();
            int i = 0, j = 0;
            while (i < debtors.size() && j < creditors.size()) {
                var debtor = debtors.get(i);
                var creditor = creditors.get(j);
                BigDecimal payment = debtor.getValue().min(creditor.getValue());
                if (payment.compareTo(ZERO) > 0) result.add(new SuggestedPayment(debtor.getKey(), creditor.getKey(), money(payment)));
                BigDecimal debtorRemaining = debtor.getValue().subtract(payment);
                BigDecimal creditorRemaining = creditor.getValue().subtract(payment);
                debtors.set(i, Map.entry(debtor.getKey(), debtorRemaining));
                creditors.set(j, Map.entry(creditor.getKey(), creditorRemaining));
                if (debtorRemaining.compareTo(ZERO) == 0) i++;
                if (creditorRemaining.compareTo(ZERO) == 0) j++;
            }
            return List.copyOf(result);
        }
    }

    static class SplitwiseService {
        private final Map<String, User> users = new ConcurrentHashMap<>();
        private final Map<String, Group> groups = new ConcurrentHashMap<>();
        private final Map<String, Expense> expenses = new ConcurrentHashMap<>();
        private final Map<String, Settlement> settlements = new ConcurrentHashMap<>();
        private final BalanceService balances = new BalanceService();
        private final List<ExpenseObserver> expenseObservers = new CopyOnWriteArrayList<>();
        private final List<SettlementObserver> settlementObservers = new CopyOnWriteArrayList<>();

        void addObserver(ExpenseObserver observer) { expenseObservers.add(Objects.requireNonNull(observer)); }
        void addObserver(SettlementObserver observer) { settlementObservers.add(Objects.requireNonNull(observer)); }

        User createUser(String name, String email) {
            User user = new User(UUID.randomUUID().toString(), name, email);
            users.put(user.id(), user);
            return user;
        }
        Group createGroup(String name) {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("group name is required");
            Group group = new Group(UUID.randomUUID().toString(), name);
            groups.put(group.id(), group);
            return group;
        }
        void addUserToGroup(String groupId, String userId) {
            Group group = requireGroup(groupId); requireUser(userId); group.addMember(userId);
        }
        void removeUserFromGroup(String groupId, String userId) {
            Group group = requireGroup(groupId);
            if (!group.contains(userId)) throw new IllegalArgumentException("user is not a group member");
            // Historical expenses remain. A member can leave only after settling all group debts.
            Map<String, Map<String, BigDecimal>> snapshot = balances.snapshot(groupId);
            BigDecimal owes = snapshot.getOrDefault(userId, Map.of()).values().stream().reduce(ZERO, BigDecimal::add);
            BigDecimal owed = snapshot.values().stream().map(row -> row.getOrDefault(userId, ZERO)).reduce(ZERO, BigDecimal::add);
            if (owes.compareTo(ZERO) > 0 || owed.compareTo(ZERO) > 0) throw new IllegalStateException("settle outstanding balances before leaving");
            group.removeMember(userId);
        }

        Expense addGroupExpense(String groupId, String description, BigDecimal total, String payerId,
                                List<String> participants, SplitType type, List<BigDecimal> values) {
            Group group = requireGroup(groupId);
            validateExpenseMembers(group, payerId, participants);
            return createExpense(groupId, description, total, payerId, participants, type, values);
        }

        Expense addPersonalExpense(String description, BigDecimal total, String payerId,
                                   List<String> participants, SplitType type, List<BigDecimal> values) {
            participants.forEach(this::requireUser); requireUser(payerId);
            String scope = personalScope(participants);
            return createExpense(scope, description, total, payerId, participants, type, values);
        }

        private Expense createExpense(String scope, String description, BigDecimal rawTotal, String payerId,
                                      List<String> participants, SplitType type, List<BigDecimal> values) {
            requireUser(payerId);
            BigDecimal total = money(rawTotal);
            List<Split> splits = SplitFactory.get(type).calculate(total, participants, values == null ? List.of() : values);
            // Validate before mutating any balance.
            Expense expense = new Expense(UUID.randomUUID().toString(), scope, description, total, payerId, splits, Instant.now());
            for (Split split : splits) {
                requireUser(split.userId());
                if (!split.userId().equals(payerId)) balances.addDebt(scope, split.userId(), payerId, split.amount());
            }
            expenses.put(expense.id(), expense);
            expenseObservers.forEach(o -> o.onExpense(expense));
            return expense;
        }

        Settlement settleGroup(String groupId, String debtorId, String creditorId, BigDecimal amount) {
            Group group = requireGroup(groupId);
            if (!group.contains(debtorId) || !group.contains(creditorId)) throw new IllegalArgumentException("both users must be group members");
            return settle(groupId, debtorId, creditorId, amount);
        }
        Settlement settlePersonal(String userA, String userB, String debtorId, String creditorId, BigDecimal amount) {
            requireUser(userA); requireUser(userB);
            if (!Set.of(userA, userB).contains(debtorId) || !Set.of(userA, userB).contains(creditorId))
                throw new IllegalArgumentException("settlement users must belong to this pair");
            return settle(personalScope(List.of(userA, userB)), debtorId, creditorId, amount);
        }
        private Settlement settle(String scope, String debtor, String creditor, BigDecimal amount) {
            requireUser(debtor); requireUser(creditor);
            balances.settle(scope, debtor, creditor, amount);
            Settlement settlement = new Settlement(UUID.randomUUID().toString(), scope, debtor, creditor, amount, Instant.now());
            settlements.put(settlement.id(), settlement);
            settlementObservers.forEach(o -> o.onSettlement(settlement));
            return settlement;
        }

        Map<String, Map<String, BigDecimal>> getBalances(String scopeId) { return balances.snapshot(scopeId); }
        List<SuggestedPayment> simplifyGroupDebts(String groupId) {
            requireGroup(groupId);
            return DebtSimplifier.simplify(balances.snapshot(groupId));
        }
        Collection<Expense> getExpenses() { return List.copyOf(expenses.values()); }
        private User requireUser(String id) {
            User user = users.get(id); if (user == null) throw new IllegalArgumentException("unknown user: " + id); return user;
        }
        private Group requireGroup(String id) {
            Group group = groups.get(id); if (group == null) throw new IllegalArgumentException("unknown group: " + id); return group;
        }
        private void validateExpenseMembers(Group group, String payer, List<String> participants) {
            if (!group.contains(payer)) throw new IllegalArgumentException("payer must be a group member");
            for (String id : participants) if (!group.contains(id)) throw new IllegalArgumentException("all participants must be group members: " + id);
        }
        private static String personalScope(List<String> ids) {
            if (ids.size() < 2) throw new IllegalArgumentException("personal expense needs at least two users");
            List<String> sorted = new ArrayList<>(new HashSet<>(ids));
            if (sorted.size() != 2) throw new IllegalArgumentException("one-to-one expense must have exactly two distinct users");
            Collections.sort(sorted);
            return "PERSONAL:" + sorted.get(0) + ":" + sorted.get(1);
        }
    }

    private static void printBalances(SplitwiseService service, String scope, Map<String, User> users) {
        System.out.println("Balances for " + scope + ":");
        Map<String, Map<String, BigDecimal>> snapshot = service.getBalances(scope);
        if (snapshot.isEmpty()) { System.out.println("  No outstanding balances"); return; }
        snapshot.forEach((debtor, creditors) -> creditors.forEach((creditor, amount) ->
                System.out.println("  " + users.get(debtor).name() + " owes " + users.get(creditor).name() + " Rs " + amount)));
    }

    public static void main(String[] args) {
        SplitwiseService app = new SplitwiseService();
        ConsoleNotificationObserver notifications = new ConsoleNotificationObserver();
        app.addObserver((ExpenseObserver) notifications);
        app.addObserver((SettlementObserver) notifications);

        User alice = app.createUser("Alice", "alice@example.com");
        User bob = app.createUser("Bob", "bob@example.com");
        User charlie = app.createUser("Charlie", "charlie@example.com");
        User david = app.createUser("David", "david@example.com");
        Map<String, User> userLookup = Map.of(alice.id(), alice, bob.id(), bob, charlie.id(), charlie, david.id(), david);

        Group trip = app.createGroup("Goa Trip");
        for (User user : userLookup.values()) app.addUserToGroup(trip.id(), user.id());

        System.out.println("\n--- Equal split: Rs 100 among 3 people ---");
        app.addGroupExpense(trip.id(), "Lunch", new BigDecimal("100.00"), alice.id(),
                List.of(alice.id(), bob.id(), charlie.id()), SplitType.EQUAL, List.of());
        printBalances(app, trip.id(), userLookup); // Bob 33.33, Charlie 33.34 owe Alice (last gets remainder)

        System.out.println("\n--- Exact split: Rs 700 ---");
        app.addGroupExpense(trip.id(), "Dinner", new BigDecimal("700.00"), bob.id(),
                List.of(alice.id(), charlie.id(), david.id()), SplitType.EXACT,
                List.of(new BigDecimal("200"), new BigDecimal("300"), new BigDecimal("200")));
        printBalances(app, trip.id(), userLookup);

        System.out.println("\n--- Debt simplification suggestions (does not settle) ---");
        for (SuggestedPayment p : app.simplifyGroupDebts(trip.id()))
            System.out.println("  " + userLookup.get(p.fromUserId()).name() + " pays " + userLookup.get(p.toUserId()).name() + " Rs " + p.amount());

        System.out.println("\n--- Partial settlement ---");
        app.settleGroup(trip.id(), alice.id(), bob.id(), new BigDecimal("10.00"));
        printBalances(app, trip.id(), userLookup);

        System.out.println("\n--- One-to-one equal expense ---");
        app.addPersonalExpense("Coffee", new BigDecimal("40.00"), alice.id(),
                List.of(alice.id(), bob.id()), SplitType.EQUAL, List.of());
        String personalScope = "PERSONAL:" + List.of(alice.id(), bob.id()).stream().sorted().reduce((a,b) -> a + ":" + b).orElseThrow();
        printBalances(app, personalScope, userLookup);

        System.out.println("\n--- Percentage split example (60/40) ---");
        app.addGroupExpense(trip.id(), "Cab", new BigDecimal("250.00"), charlie.id(),
                List.of(charlie.id(), david.id()), SplitType.PERCENTAGE,
                List.of(new BigDecimal("60"), new BigDecimal("40")));
        printBalances(app, trip.id(), userLookup);
    }
}
