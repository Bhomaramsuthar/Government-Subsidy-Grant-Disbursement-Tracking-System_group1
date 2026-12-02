package com.sgdts.sgdts.documents;
import java.util.UUID;
public interface DocumentContentStorage {
 StoredObject store(UUID groupId,int version,String contentType,byte[] content);
 byte[] load(ApplicationDocument document);
 void delete(String storageKey);
 record StoredObject(String storageKey,byte[] databaseContent){}
}
