import { createBrowserRouter } from 'react-router'
import { HomePage } from '@/pages/home-page'
import { LoginPage } from '@/pages/login-page'
import { NewOrganizationPage } from '@/pages/new-organization-page'
import { NotFoundPage } from '@/pages/not-found-page'
import { OrganizationPage } from '@/pages/organization-page'
import { RegisterPage } from '@/pages/register-page'
import { RequireAuth } from './require-auth'

export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  { path: '/register', element: <RegisterPage /> },
  {
    element: <RequireAuth />,
    children: [
      { index: true, element: <HomePage /> },
      { path: 'organization', element: <OrganizationPage /> },
      { path: 'organizations/new', element: <NewOrganizationPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
