package com.twocare.model.event;

/**
 * Application event fired after an appointment status change.
 * Triggers an outbound call notification to the patient.
 */
public class OutboundCallEvent {

    private final String phone;
    private final String appointmentId;
    private final String patientName;
    private final String doctorName;
    private final String hospitalName;
    private final String status; // "confirmed", "cancelled", "rescheduled"
    private final String appointmentDate;
    private final String appointmentTime;
    private final String message;

    public OutboundCallEvent(String phone, String appointmentId, String patientName,
                              String doctorName, String hospitalName,
                              String status, String appointmentDate, String appointmentTime) {
        this.phone = phone;
        this.appointmentId = appointmentId;
        this.patientName = patientName;
        this.doctorName = doctorName;
        this.hospitalName = hospitalName;
        this.status = status;
        this.appointmentDate = appointmentDate;
        this.appointmentTime = appointmentTime;
        this.message = buildMessage();
    }

    private String buildMessage() {
        String action = switch (status) {
            case "cancelled"    -> "has been cancelled";
            case "rescheduled"  -> "has been rescheduled to " + appointmentDate + " at " + appointmentTime;
            default             -> "is confirmed for " + appointmentDate + " at " + appointmentTime;
        };
        return "Hello! This is 2Care Health. We are calling to inform you that your appointment with "
                + doctorName + " " + action + ". Thank you for choosing " + hospitalName + ".";
    }

    public String getPhone()            { return phone; }
    public String getAppointmentId()    { return appointmentId; }
    public String getPatientName()      { return patientName; }
    public String getDoctorName()       { return doctorName; }
    public String getHospitalName()     { return hospitalName; }
    public String getStatus()           { return status; }
    public String getAppointmentDate()  { return appointmentDate; }
    public String getAppointmentTime()  { return appointmentTime; }
    public String getMessage()          { return message; }
}
