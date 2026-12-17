package com.example.ningjingspa.res;

import java.time.LocalDateTime;

public class AppointmentRes {

	private Integer appointmentId;
    private Integer userId;
    private String userName;
    private LocalDateTime appointmentTime;
    private String status;
    private String productName;
    private Integer oilId;
    private String oilName;
    private String healthNotes;
    
	public Integer getAppointmentId() {
		return appointmentId;
	}
	public void setAppointmentId(Integer appointmentId) {
		this.appointmentId = appointmentId;
	}
	public Integer getUserId() {
		return userId;
	}
	public void setUserId(Integer userId) {
		this.userId = userId;
	}
	public String getUserName() {
		return userName;
	}
	public void setUserName(String userName) {
		this.userName = userName;
	}
	public LocalDateTime getAppointmentTime() {
		return appointmentTime;
	}
	public void setAppointmentTime(LocalDateTime appointmentTime) {
		this.appointmentTime = appointmentTime;
	}
	public String getStatus() {
		return status;
	}
	public void setStatus(String status) {
		this.status = status;
	}
	public String getProductName() {
		return productName;
	}
	public void setProductName(String productName) {
		this.productName = productName;
	}
	public Integer getOilId() {
		return oilId;
	}
	public void setOilId(Integer oilId) {
		this.oilId = oilId;
	}
	public String getOilName() {
		return oilName;
	}
	public void setOilName(String oilName) {
		this.oilName = oilName;
	}
	public String getHealthNotes() {
		return healthNotes;
	}
	public void setHealthNotes(String healthNotes) {
		this.healthNotes = healthNotes;
	}
    
    
}
