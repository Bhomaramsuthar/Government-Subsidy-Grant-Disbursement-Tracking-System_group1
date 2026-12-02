package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.common.BusinessException;
import org.springframework.stereotype.Component;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
public class DocumentFileValidator {
    private static final long MAX_BYTES=10L*1024*1024;
    private static final byte[] PNG={(byte)0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a};
    private static final byte[] OLE={(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1};
    public ValidatedFile validate(String originalName,String declaredType,byte[] content){
        if(content==null||content.length==0)throw new BusinessException("The uploaded document is empty");
        if(content.length>MAX_BYTES)throw new BusinessException("Files must be 10 MB or smaller");
        String normalized=originalName==null?"":originalName.replace('\\','/');
        if(normalized.split("/").length>1&&java.util.Arrays.stream(normalized.split("/")).anyMatch(part->part.equals("..")||part.equals(".")))throw new BusinessException("Filename must not contain path traversal segments");
        String name=normalized.substring(normalized.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]", "").trim();
        if(name.isBlank()||name.equals(".")||name.equals("..")||name.length()>255)throw new BusinessException("Filename is invalid or too long");
        String ext=name.contains(".")?name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT):"";
        String mime=declaredType==null?"":declaredType.toLowerCase(Locale.ROOT).split(";",2)[0].trim();
        String actual=switch(ext){case "pdf"->"application/pdf";case "jpg","jpeg"->"image/jpeg";case "png"->"image/png";case "doc"->"application/msword";case "docx"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";default->null;};
        if(ext.equals("txt"))actual="text/plain";
        if(actual==null)throw new BusinessException("Upload a PDF, JPG, JPEG, PNG, DOC, or DOCX file");
        if(!actual.equals(mime))throw new BusinessException("File extension and declared MIME type do not match");
        boolean valid=switch(ext){case "pdf"->starts(content,new byte[]{0x25,0x50,0x44,0x46,0x2d});case "jpg","jpeg"->content.length>=3&&(content[0]&255)==255&&(content[1]&255)==216&&(content[2]&255)==255;case "png"->starts(content,PNG);case "doc"->starts(content,OLE);case "docx"->validDocx(content);case "txt"->validText(content);default->false;};
        if(!valid)throw new BusinessException("Document content does not match a supported file format");
        return new ValidatedFile(name,actual,content);
    }
    private boolean starts(byte[] bytes,byte[] prefix){if(bytes.length<prefix.length)return false;for(int i=0;i<prefix.length;i++)if(bytes[i]!=prefix[i])return false;return true;}
    private boolean validText(byte[] bytes){try{String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();return text.indexOf('\0')<0;}catch(Exception e){return false;}}
    private boolean validDocx(byte[] bytes){if(bytes.length<4||bytes[0]!='P'||bytes[1]!='K')return false;boolean types=false,document=false,macro=false;long expanded=0;int entries=0;try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(bytes))){ZipEntry e;byte[] buffer=new byte[8192];while((e=in.getNextEntry())!=null){if(++entries>2000)return false;String n=e.getName().toLowerCase(Locale.ROOT).replace('\\','/');if(n.startsWith("/")||java.util.Arrays.stream(n.split("/")).anyMatch(part->part.equals("..")))return false;if(n.equals("[content_types].xml"))types=true;if(n.equals("word/document.xml"))document=true;if(n.endsWith("vbaproject.bin"))macro=true;int count;while((count=in.read(buffer))!=-1){expanded+=count;if(expanded>50L*1024*1024)return false;}}}catch(Exception e){return false;}return types&&document&&!macro;}
    public record ValidatedFile(String fileName,String contentType,byte[] bytes){}
}
