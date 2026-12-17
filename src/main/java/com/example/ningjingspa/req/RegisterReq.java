package com.example.ningjingspa.req;

public class RegisterReq {

	private String email;
	
	private String name;
	
	private String password;
	
	private int age;

	private Boolean privacyConsent;

	private Boolean marketingConsent;

	private String consentVersion;

	

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public int getAge() {
		return age;
	}

	public void setAge(int age) {
		this.age = age;
	}

	public Boolean getPrivacyConsent() {
		return privacyConsent;
	}

	public void setPrivacyConsent(Boolean privacyConsent) {
		this.privacyConsent = privacyConsent;
	}

	public Boolean getMarketingConsent() {
		return marketingConsent;
	}

	public void setMarketingConsent(Boolean marketingConsent) {
		this.marketingConsent = marketingConsent;
	}

	public String getConsentVersion() {
		return consentVersion;
	}

	public void setConsentVersion(String consentVersion) {
		this.consentVersion = consentVersion;
	}

	public RegisterReq() {
		super();
		// TODO Auto-generated constructor stub
	}

	public RegisterReq(String email, String name, String password, int age) {
		super();
		this.email = email;
		this.name = name;
		this.password = password;
		this.age = age;
	}
	
	
	
}