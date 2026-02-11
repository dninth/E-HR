import type { Recordable } from '@vben/types';

import { requestClient } from '#/api/request';

export namespace SystemUserApi {
  export interface RoleOption {
    id: number | string;
    name: string;
  }

  export interface SystemUser {
    [key: string]: any;
    createTime?: string;
    email?: string;
    homePath?: string;
    id: number | string;
    roleIds?: Array<number | string>;
    realName: string;
    remark?: string;
    roles: string[];
    status?: 0 | 1;
    username: string;
  }

  export type UserUpsertPayload = Partial<
    Pick<SystemUser, 'createTime' | 'homePath' | 'remark' | 'status'>
  > &
    Pick<SystemUser, 'email' | 'realName' | 'roleIds' | 'username'>;
}

/**
 * 获取用户列表数据（Mock）
 */
export async function getUserList(params: Recordable<any>) {
  return requestClient.get<{
    items: SystemUserApi.SystemUser[];
    total: number;
  }>('/system/user/list', { params });
}

/**
 * 获取角色选项（用于用户表单角色下拉框）
 */
export async function getUserRoleOptions() {
  return requestClient.get<SystemUserApi.RoleOption[]>(
    '/system/user/role/options',
  );
}

/**
 * 以下写操作在演示 Mock 环境会被后端拦截（403），仅保留接口形态
 */
export async function createUser(data: SystemUserApi.UserUpsertPayload) {
  return requestClient.post('/system/user', data);
}

export async function updateUser(
  id: number | string,
  data: Partial<SystemUserApi.UserUpsertPayload>,
) {
  return requestClient.put(`/system/user/${id}`, data);
}

export async function deleteUser(id: number | string) {
  return requestClient.delete(`/system/user/${id}`);
}
