/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.securitiestransferchargesearch.services

import uk.gov.hmrc.securitiestransferchargesearch.models.EtmpTransactionSummaryResponse
import uk.gov.hmrc.http.HeaderCarrier
import scala.concurrent.Future

trait DashboardService:
  def getRecentTransactions(stcId: String)(using HeaderCarrier): Future[EtmpTransactionSummaryResponse]
  def getReadyToPayTransactions(stcId: String)(using HeaderCarrier): Future[EtmpTransactionSummaryResponse]
  def getOverdueTransactions(stcId: String)(using HeaderCarrier): Future[EtmpTransactionSummaryResponse]
  def getContingentTransactions(stcId: String)(using HeaderCarrier): Future[EtmpTransactionSummaryResponse]
  def getSubmissionSummary(stcId: String, submissionId: String)(using HeaderCarrier): Future[EtmpTransactionSummaryResponse]

object DashboardService:
  enum P1Parameters:
    case submissionId, submissionDateRange, clientReference, utrn, buyerName, sellerName, companyName

  enum V1Parameters:
    case unpaid, overdue, contingent
