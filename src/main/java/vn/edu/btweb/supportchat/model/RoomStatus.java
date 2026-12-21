package vn.edu.btweb.supportchat.model;

/**
 * Trang thai cua mot phien chat ho tro khach hang.
 */
public enum RoomStatus {
    WAITING, // Khach hang da mo phien, dang cho nhan vien CSKH tiep nhan
    ACTIVE,  // Nhan vien CSKH da tiep nhan va dang trao doi
    CLOSED   // Phien ho tro da ket thuc
}
