import { defineOverridesPreferences } from '@vben/preferences';

/**
 * @description 项目配置文件
 * 只需要覆盖项目中的一部分配置，不需要的配置不用覆盖，会自动使用默认配置
 * !!! 更改配置后请清空缓存，否则可能不生效
 */
export const overridesPreferences = defineOverridesPreferences({
  // overrides
  app: {
    name: 'LGF',
    defaultHomePath: '/workspace',
    authPageLayout: 'panel-center',
    // 左侧菜单/动态路由由后端 /menu/all 下发
    accessMode: 'backend',
    // 启用 refresh token 标准流程：401 时自动调用 /auth/refresh 获取新 accessToken
    enableRefreshToken: true,
  },
  theme: {
    mode: 'light',
  },
});
