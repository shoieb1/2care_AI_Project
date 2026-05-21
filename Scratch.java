public class Scratch {
    public static void main(String[] args) {
        String reply = "Here is your info. (function=book_appointment>{\"appointment_date\": \"2026-05-21\",\"appointment_time\": \"16:00\",\"doctor_name\": \"Dr. Priya Sharma\",\"patient_email\": \"shoiebsulthan57666@abcd.com\",\"patient_name\": \"Shoieb Sulthan\",\"patient_phone\": \"+919381965571\",\"reason\": \"Fever\",\"speciality\": \"General Medicine\"})";
        String cleaned = reply.replaceAll("(?is)[<\\(\\[]?\\s*function=.*$", "");
        System.out.println("Original: " + reply);
        System.out.println("Cleaned: " + cleaned);
    }
}
