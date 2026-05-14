package com.secres.secresmail;

import jakarta.mail.BodyPart;

public class AttachmentInfo {
	private String fileName;
	private BodyPart bodyPart;

	// Constructor để gán giá trị khi tạo mới đối tượng
	public AttachmentInfo(String fileName, BodyPart bodyPart) {
		this.fileName = fileName;
		this.bodyPart = bodyPart;
	}

	public String getFileName() {
		return fileName;
	}

	public BodyPart getBodyPart() {
		return bodyPart;
	}

	// Ghi đè toString để khi hiển thị lên giao diện (nếu dùng List) sẽ hiện tên file
	@Override
	public String toString() {
		return fileName;
	}

	// Method này trả về đối tượng bodyPart dưới dạng Object
	// giúp khớp với lệnh ép kiểu (BodyPart) info.getPart() ở file View.java
	public Object getPart() {
		return bodyPart;
	}
}