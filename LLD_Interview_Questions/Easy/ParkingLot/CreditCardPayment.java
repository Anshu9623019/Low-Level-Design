package LLD_Interview_Questions.Easy.ParkingLot;

public class CreditCardPayment implements PaymentStrategy {
    public CreditCardPayment(double fee) {
    }
    @Override
    public void processPayment(double amount) {
        System.out.println("Processing credit card payment of $" + amount);
    }
}
