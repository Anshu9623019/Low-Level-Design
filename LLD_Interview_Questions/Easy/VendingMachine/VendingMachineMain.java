package LLD_Interview_Questions.Easy.VendingMachine;

import java.util.HashMap;
import java.util.Map;


// =========================
// Product
// =========================

class Product {

    private int code;
    private String name;
    private int price;

    public Product() {
    }

    public Product(int code, String name, int price) {
        this.code = code;
        this.name = name;
        this.price = price;
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getPrice() {
        return price;
    }

    public void setPrice(int price) {
        this.price = price;
    }
}


// =========================
// Inventory Manager
// =========================

class InventoryManager {

    private final Map<Integer, Integer> stockMap = new HashMap<>();
    private final Map<Integer, Product> itemMap = new HashMap<>();

    public void addProduct(int code, Product product, int quantity) {

        itemMap.put(code, product);

        stockMap.put(
                code,
                stockMap.getOrDefault(code, 0) + quantity
        );
    }

    public boolean isAvailable(int code) {
        return stockMap.getOrDefault(code, 0) > 0;
    }

    public void reduceStock(int code) {

        if (!isAvailable(code)) {
            throw new IllegalStateException(
                    "Product is out of stock"
            );
        }

        stockMap.put(
                code,
                stockMap.get(code) - 1
        );
    }

    public Product getProduct(int code) {
        return itemMap.get(code);
    }

    public void refill(Product product, int quantity) {

        itemMap.put(product.getCode(), product);

        stockMap.put(
                product.getCode(),
                stockMap.getOrDefault(product.getCode(), 0)
                        + quantity
        );
    }

    public int getStock(int code) {
        return stockMap.getOrDefault(code, 0);
    }
}


// =========================
// Coin
// =========================

enum Coin {

    PENNY(1),
    NICKEL(5),
    DIME(10),
    QUARTER(25);

    private final int value;

    Coin(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}


// =========================
// State
// =========================

abstract class VendingMachineState {

    protected final VendingMachine machine;

    protected VendingMachineState(VendingMachine machine) {
        this.machine = machine;
    }

    public abstract void insertCoin(Coin coin);

    public abstract void selectItem(int code);

    public abstract void dispense();

    public abstract void refund();

    public abstract void refill(Product product, int quantity);
}


// =========================
// Vending Machine
// =========================

class VendingMachine {

    private static final VendingMachine INSTANCE =
            new VendingMachine();

    private VendingMachineState currentState;

    private final InventoryManager inventoryManager;

    private int balance;

    private int selectedItemCode;


    // Private constructor because this is Singleton
    private VendingMachine() {

        this.inventoryManager = new InventoryManager();

        this.balance = 0;
        this.selectedItemCode = 0;

        this.currentState = new IdleState(this);
    }


    public static VendingMachine getInstance() {
        return INSTANCE;
    }


    // =========================
    // Public APIs
    // =========================

    public void insertCoin(Coin coin) {
        currentState.insertCoin(coin);
    }

    public void selectItem(int code) {
        currentState.selectItem(code);
    }

    public void dispense() {
        currentState.dispense();
    }

    public void refund() {
        currentState.refund();
    }

    public void refill(Product product, int quantity) {
        currentState.refill(product, quantity);
    }


    // =========================
    // Machine Operations
    // =========================

    public void dispenseItem() {

        Product product =
                inventoryManager.getProduct(selectedItemCode);

        if (product == null) {
            System.out.println("Product not found.");
            reset();
            setState(new IdleState(this));
            return;
        }

        if (!inventoryManager.isAvailable(selectedItemCode)) {
            System.out.println("Product is out of stock.");
            reset();
            setState(new IdleState(this));
            return;
        }

        if (balance < product.getPrice()) {
            System.out.println(
                    "Insufficient balance. Required: "
                            + product.getPrice()
                            + ", Current: "
                            + balance
            );
            return;
        }


        // Reduce stock
        inventoryManager.reduceStock(selectedItemCode);


        // Calculate change
        int change =
                balance - product.getPrice();


        // Reset balance
        balance = 0;


        System.out.println(
                "Dispensed: "
                        + product.getName()
        );


        if (change > 0) {

            System.out.println(
                    "Returning change: "
                            + change
            );
        }


        reset();

        setState(
                new IdleState(this)
        );
    }


    public void refundBalance() {

        if (balance > 0) {

            System.out.println(
                    "Refunding: "
                            + balance
            );

        } else {

            System.out.println(
                    "No balance to refund."
            );
        }

        balance = 0;
    }


    public void reset() {

        selectedItemCode = 0;
        balance = 0;
    }


    public void addBalance(int value) {

        balance += value;
    }


    public Product getSelectedItem() {

        return inventoryManager.getProduct(
                selectedItemCode
        );
    }


    // =========================
    // Getters / Setters
    // =========================

    public void setSelectedItemCode(int code) {

        this.selectedItemCode = code;
    }


    public int getSelectedItemCode() {

        return selectedItemCode;
    }


    public void setState(
            VendingMachineState state) {

        this.currentState = state;
    }


    public VendingMachineState getCurrentState() {

        return currentState;
    }


    public InventoryManager getInventoryManager() {

        return inventoryManager;
    }


    public int getBalance() {

        return balance;
    }
}


// =========================
// IDLE STATE
// =========================

class IdleState extends VendingMachineState {

    public IdleState(VendingMachine machine) {
        super(machine);
    }


    @Override
    public void insertCoin(Coin coin) {

        machine.addBalance(
                coin.getValue()
        );

        System.out.println(
                "Coin inserted: "
                        + coin.getValue()
        );

        System.out.println(
                "Current balance: "
                        + machine.getBalance()
        );
    }


    @Override
    public void selectItem(int code) {

        if (!machine
                .getInventoryManager()
                .isAvailable(code)) {

            System.out.println(
                    "Item is not available."
            );

            return;
        }


        machine.setSelectedItemCode(code);

        machine.setState(
                new ItemSelectedState(machine)
        );


        System.out.println(
                "Item selected: "
                        + code
        );
    }


    @Override
    public void dispense() {

        System.out.println(
                "No item selected."
        );
    }


    @Override
    public void refund() {

        System.out.println(
                "No money to refund."
        );
    }


    @Override
    public void refill(
            Product product,
            int quantity) {

        machine
                .getInventoryManager()
                .refill(product, quantity);

        System.out.println(
                quantity
                        + " "
                        + product.getName()
                        + " item(s) refilled."
        );
    }
}


// =========================
// ITEM SELECTED STATE
// =========================

class ItemSelectedState
        extends VendingMachineState {

    public ItemSelectedState(
            VendingMachine machine) {

        super(machine);
    }


    @Override
    public void insertCoin(Coin coin) {

        machine.addBalance(
                coin.getValue()
        );

        System.out.println(
                "Coin inserted: "
                        + coin.getValue()
        );


        Product product =
                machine.getSelectedItem();


        if (product == null) {

            System.out.println(
                    "Selected product not found."
            );

            return;
        }


        int price =
                product.getPrice();


        if (machine.getBalance() >= price) {

            System.out.println(
                    "Sufficient money received."
            );

            machine.setState(
                    new HasMoneyState(machine)
            );
        } else {

            System.out.println(
                    "Remaining amount: "
                            + (price
                            - machine.getBalance())
            );
        }
    }


    @Override
    public void selectItem(int code) {

        System.out.println(
                "Item is already selected."
        );
    }


    @Override
    public void dispense() {

        System.out.println(
                "Please insert sufficient money."
        );
    }


    @Override
    public void refund() {

        machine.refundBalance();

        machine.reset();

        machine.setState(
                new IdleState(machine)
        );
    }


    @Override
    public void refill(
            Product product,
            int quantity) {

        System.out.println(
                "Cannot refill while an item "
                        + "is selected."
        );
    }
}


// =========================
// HAS MONEY STATE
// =========================

class HasMoneyState
        extends VendingMachineState {

    public HasMoneyState(
            VendingMachine machine) {

        super(machine);
    }


    @Override
    public void insertCoin(Coin coin) {

        machine.addBalance(
                coin.getValue()
        );

        System.out.println(
                "Additional coin inserted: "
                        + coin.getValue()
        );
    }


    @Override
    public void selectItem(int code) {

        System.out.println(
                "Item is already selected."
        );
    }


    @Override
    public void dispense() {

        machine.setState(
                new DispensingState(machine)
        );

        machine.dispenseItem();
    }


    @Override
    public void refund() {

        machine.refundBalance();

        machine.reset();

        machine.setState(
                new IdleState(machine)
        );
    }


    @Override
    public void refill(
            Product product,
            int quantity) {

        System.out.println(
                "Cannot refill during a transaction."
        );
    }
}


// =========================
// DISPENSING STATE
// =========================

class DispensingState
        extends VendingMachineState {

    public DispensingState(
            VendingMachine machine) {

        super(machine);
    }


    @Override
    public void insertCoin(Coin coin) {

        System.out.println(
                "Currently dispensing. "
                        + "Please wait."
        );
    }


    @Override
    public void selectItem(int code) {

        System.out.println(
                "Currently dispensing. "
                        + "Please wait."
        );
    }


    @Override
    public void dispense() {

        System.out.println(
                "Already dispensing."
        );
    }


    @Override
    public void refund() {

        System.out.println(
                "Dispensing in progress. "
                        + "Refund not allowed."
        );
    }


    @Override
    public void refill(
            Product product,
            int quantity) {

        System.out.println(
                "Cannot refill while dispensing."
        );
    }
}


// =========================
// MAIN
// =========================

public class VendingMachineMain {

    public static void main(String[] args) {

        VendingMachine machine =
                VendingMachine.getInstance();


        // =========================
        // Add products
        // =========================

        Product water =
                new Product(
                        101,
                        "Water",
                        20
                );

        Product chips =
                new Product(
                        102,
                        "Chips",
                        30
                );


        machine.refill(water, 2);

        machine.refill(chips, 1);


        System.out.println(
                "\n===== BUY WATER ====="
        );


        // Select water
        machine.selectItem(101);


        // Insert 10
        machine.insertCoin(
                Coin.NICKEL
        );

        // Insert another 10
        machine.insertCoin(
                Coin.NICKEL
        );


        // Dispense
        machine.dispense();


        System.out.println(
                "\n===== BUY CHIPS ====="
        );


        machine.selectItem(102);


        // 25
        machine.insertCoin(
                Coin.QUARTER
        );


        // Need 5 more
        machine.insertCoin(
                Coin.NICKEL
        );


        machine.dispense();


        System.out.println(
                "\n===== REFUND TEST ====="
        );


        machine.selectItem(101);

        machine.insertCoin(
                Coin.NICKEL
        );

        machine.refund();


        System.out.println(
                "\n===== OUT OF STOCK TEST ====="
        );


        machine.selectItem(102);


        System.out.println(
                "\n===== FINAL TEST ====="
        );


        machine.selectItem(101);

        machine.insertCoin(
                Coin.QUARTER
        );

        machine.dispense();
    }
}