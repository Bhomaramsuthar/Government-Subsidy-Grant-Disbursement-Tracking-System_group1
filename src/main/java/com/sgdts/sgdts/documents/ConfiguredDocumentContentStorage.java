package com.sgdts.sgdts.documents;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.UUID;

/** Private Supabase Storage when configured; otherwise the existing private PostgreSQL bytea store. */
@Component
public class ConfiguredDocumentContentStorage implements DocumentContentStorage {
 private final String baseUrl;private final String serviceKey;private final String bucket;private final RestClient http;
 public ConfiguredDocumentContentStorage(@Value("${sgdts.document-storage.supabase-url:}")String baseUrl,@Value("${sgdts.document-storage.supabase-service-key:}")String serviceKey,@Value("${sgdts.document-storage.bucket:sgdts-private-documents}")String bucket){this.baseUrl=baseUrl==null?"":baseUrl.trim();this.serviceKey=serviceKey==null?"":serviceKey.trim();this.bucket=bucket==null?"":bucket.trim();if(!this.baseUrl.isEmpty()&&(this.serviceKey.isEmpty()||this.bucket.isEmpty()))throw new IllegalStateException("Configure Supabase document storage URL, service key and bucket together");if(this.baseUrl.isEmpty()&&!this.serviceKey.isEmpty())throw new IllegalStateException("Supabase document service key requires a storage URL");this.http=RestClient.create();}
 public StoredObject store(UUID groupId,int version,String contentType,byte[] content){if(baseUrl.isEmpty())return new StoredObject(null,content);String key="documents/"+groupId+"/v"+version+"/"+UUID.randomUUID();try{http.post().uri(objectUrl(key)).header("apikey",serviceKey).header(HttpHeaders.AUTHORIZATION,"Bearer "+serviceKey).header(HttpHeaders.CONTENT_TYPE,contentType).header("x-upsert","false").body(content).retrieve().toBodilessEntity();return new StoredObject(key,null);}catch(Exception e){throw new IllegalStateException("Private document storage upload failed",e);}}
 public byte[] load(ApplicationDocument doc){if(doc.getStorageKey()==null||doc.getStorageKey().isBlank()){if(doc.getContent()==null)throw new IllegalStateException("Document content is unavailable");return doc.getContent();}try{return http.get().uri(objectUrl(doc.getStorageKey())).header("apikey",serviceKey).header(HttpHeaders.AUTHORIZATION,"Bearer "+serviceKey).retrieve().body(byte[].class);}catch(Exception e){throw new IllegalStateException("Private document storage download failed",e);}}
 public void delete(String key){if(key==null||key.isBlank()||baseUrl.isEmpty())return;try{http.delete().uri(objectUrl(key)).header("apikey",serviceKey).header(HttpHeaders.AUTHORIZATION,"Bearer "+serviceKey).retrieve().toBodilessEntity();}catch(Exception ignored){}}
 private String objectUrl(String key){return baseUrl.replaceAll("/$","")+"/storage/v1/object/"+bucket+"/"+key;}
}
