package com.sgdts.sgdts.audit;
import jakarta.servlet.FilterChain;import jakarta.servlet.ServletException;import jakarta.servlet.http.HttpServletRequest;import jakarta.servlet.http.HttpServletResponse;import org.slf4j.MDC;import org.springframework.stereotype.Component;import org.springframework.web.filter.OncePerRequestFilter;import java.io.IOException;import java.util.UUID;
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@Component
public class CorrelationIdFilter extends OncePerRequestFilter{
 @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
  String incoming=request.getHeader("X-Correlation-ID");String id=incoming!=null&&incoming.matches("[A-Za-z0-9._-]{1,80}")?incoming:UUID.randomUUID().toString();MDC.put("correlationId",id);response.setHeader("X-Correlation-ID",id);try{chain.doFilter(request,response);}finally{MDC.remove("correlationId");}
 }
}
