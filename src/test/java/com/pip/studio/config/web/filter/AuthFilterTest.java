package com.pip.studio.config.web.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.service.AuthSessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.env.MockEnvironment;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class AuthFilterTest {

    @Mock
    private TbUserMapper userMapper;
    @Mock
    private AuthSessionService authSessionService;

    private AuthFilter authFilter;

    @BeforeEach
    void setUp() {
        authFilter = new AuthFilter(userMapper, authSessionService, new ObjectMapper(), new MockEnvironment());
    }

    @Test
    void allowsAnonymousRegisterRequest() throws Exception {
        MockHttpServletRequest request = request("/user/auth/register");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        authFilter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
    }

    @Test
    void allowsAnonymousWebSubCallbackRequest() throws Exception {
        MockHttpServletRequest request = request("/inspiration/hotspot/websub/callback");
        request.setParameter("callbackKey", "0123456789abcdef0123456789abcdef");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        authFilter.doFilter(
                request,
                response,
                (servletRequest, servletResponse) -> chainCalled.set(true)
        );

        assertThat(chainCalled).isTrue();
    }

    @Test
    void rejectsAnonymousProtectedRequest() throws Exception {
        MockHttpServletRequest request = request("/user/profile");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        authFilter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("\"code\":11001");
    }

    @Test
    void onlyMediaStreamGetAndHeadReachTicketValidationWithoutLogin() throws Exception {
        for (String path : new String[]{"/inspiration/subscription/item/media/stream",
                "/inspiration/subscription/item/media/playback", "/inspiration/subscription/item/detail"}) {
            for (String method : new String[]{"GET", "HEAD", "POST"}) {
                var request = request(path);
                request.setMethod(method);
                var response = new MockHttpServletResponse();
                var called = new AtomicBoolean();
                authFilter.doFilter(request, response, (req, res) -> called.set(true));
                assertThat(called.get()).isEqualTo(path.endsWith("/stream") && !method.equals("POST"));
            }
        }
    }

    @Test
    void allowsAnonymousPlatformLogoAssetsRegardlessOfImageFormat() throws Exception {
        for (String path : new String[]{
                "/assets/images/platform-logos/catalog/platform.bmp",
                "/assets/images/platform-logos/catalog/platform.avif",
                "/assets/images/platform-logos/catalog/platform.webp"
        }) {
            MockHttpServletRequest request = request(path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean chainCalled = new AtomicBoolean(false);

            authFilter.doFilter(
                    request,
                    response,
                    (servletRequest, servletResponse) -> chainCalled.set(true)
            );

            assertThat(chainCalled)
                    .as("static asset should be public: %s", path)
                    .isTrue();
        }
    }

    @Test
    void allowsAnonymousAdminStaticEntryWithoutOpeningAdminApis() throws Exception {
        MockHttpServletRequest staticEntry = request("/admin/index.html");
        MockHttpServletResponse staticResponse = new MockHttpServletResponse();
        AtomicBoolean staticChainCalled = new AtomicBoolean(false);

        authFilter.doFilter(
                staticEntry,
                staticResponse,
                (servletRequest, servletResponse) -> staticChainCalled.set(true)
        );

        assertThat(staticChainCalled).isTrue();

        MockHttpServletRequest protectedApi = request("/admin/inspiration/news/overview");
        MockHttpServletResponse apiResponse = new MockHttpServletResponse();
        AtomicBoolean apiChainCalled = new AtomicBoolean(false);

        authFilter.doFilter(
                protectedApi,
                apiResponse,
                (servletRequest, servletResponse) -> apiChainCalled.set(true)
        );

        assertThat(apiChainCalled).isFalse();
        assertThat(apiResponse.getStatus()).isEqualTo(401);
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        return request;
    }
}
