package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;

public class JkExternalPlayerPolicyTest {
    @Test public void observedRedirectsRequireTheMatchingProviderAndEmbedRoute() {
        assertTrue(JkExternalPlayerPolicy.isPlayerRedirect("hgcloud.to", "https://hanerix.com/e/abc123?autoplay=1"));
        assertTrue(JkExternalPlayerPolicy.isPlayerRedirect("hgcloud.to", "https://vibuxer.com/e/abc123"));
        assertTrue(JkExternalPlayerPolicy.isPlayerRedirect("vidhidevip.com", "https://callistanise.com/embed/abc123"));
        assertTrue(JkExternalPlayerPolicy.isPlayerRedirect("mixdrop.top", "https://mxdrop.click/e/abc123"));
        assertTrue(JkExternalPlayerPolicy.isPlayerRedirect("mdbekjwqa.pw", "https://mxdrop.click/e/abc123"));
        assertFalse(JkExternalPlayerPolicy.isPlayerRedirect("animeav1.com", "https://hanerix.com/e/abc123"));
        assertFalse(JkExternalPlayerPolicy.isPlayerRedirect("hgcloud.to", "https://hanerix.com/advert"));
        assertFalse(JkExternalPlayerPolicy.isPlayerRedirect("vidhidevip.com", "https://hanerix.com/e/abc123"));
    }

    @Test public void rejectsSpoofsCredentialsSchemesAndNonstandardPorts() {
        for (String url : new String[]{"https://hanerix.com.evil.test/e/abc", "http://hanerix.com/e/abc",
                "https://user@hanerix.com/e/abc", "https://hanerix.com:8443/e/abc", "javascript:alert(1)", null}) {
            assertFalse(JkExternalPlayerPolicy.isPlayerRedirect("hgcloud.to", url));
        }
        assertFalse(JkExternalPlayerPolicy.isPlayerRedirect("evilhgcloud.to", "https://hanerix.com/e/abc"));
    }

}
